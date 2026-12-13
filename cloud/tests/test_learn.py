import json
import random
import time

from smartcloud import learn, packs
from smartcloud.signals import Signal


def _s(kind, strategy="", intent="amount", doc_kind="invoice", confidence=-1.0, at=None):
    return Signal("install-" + str(random.randint(0, 10**6)), kind, "how much is the <n>", strategy, doc_kind, "en", 1,
                  at or time.time(), intent, confidence)


def test_recovery_order_prefers_what_works():
    random.seed(1)
    sigs = [_s("recovered" if random.random() < 0.7 else "miss", "synonym:a->b") for _ in range(60)]
    sigs += [_s("recovered" if random.random() < 0.2 else "miss", "wordnet:a->b") for _ in range(60)]
    sigs += [_s("recovered", "spelling:a->b") for _ in range(5)]  # too few tries: not ranked
    order = learn.recovery_order(sigs)["amount"]
    assert [r["strategy"] for r in order] == ["synonym", "wordnet"]
    assert order[0]["lower"] < order[0]["success"]


def test_confidence_threshold_found():
    random.seed(2)
    sigs = []
    for _ in range(300):
        c = random.random()
        right = random.random() < c  # higher confidence, more often right
        sigs.append(_s("user_ok" if right else "user_flag", confidence=round(c, 2)))
    t = learn.confidence_thresholds(sigs)
    assert 0.6 <= t["invoice"]["min_confidence"] <= 0.95
    assert t["any"]["outcomes"] == 300


def test_drift_is_reported_not_applied():
    now = time.time()
    sigs = [_s("recovered", "synonym:a->b", at=now + i) for i in range(300)]
    sigs += [_s("miss", "synonym:a->b", at=now + 300 + i) for i in range(300)]
    report = learn.drift_report(sigs)
    assert report and report[0]["doc_kind"] == "invoice"


def test_learned_files_need_approval(tmp_path):
    private, public = packs.new_keypair()
    base = tmp_path / "base"
    base.mkdir()
    (base / "recovery.json").write_text(json.dumps({"version": 1}))
    random.seed(3)
    sigs = [_s("recovered" if random.random() < 0.7 else "miss", "synonym:a->b") for _ in range(60)]
    proposal = packs.propose(sigs, min_installs=5)
    learned = {l["file"]: l for l in proposal["learned"]}
    assert "recovery_strategies.json" in learned
    out = packs.build(base, proposal, tmp_path / "a", 4, private)
    assert not (out / "recovery_strategies.json").exists()
    learned["recovery_strategies.json"]["approved"] = True
    out = packs.build(base, proposal, tmp_path / "b", 4, private)
    data = json.loads((out / "recovery_strategies.json").read_text())
    assert data["by_intent"]["amount"][0]["strategy"] == "synonym"
    packs.verify_pack(out, public)


def test_carry_rules_from_categories_only():
    random.seed(4)
    sigs = [_s("recovered" if random.random() < 0.85 else "miss", "carry:entity", intent="followup") for _ in range(80)]
    sigs += [_s("recovered" if random.random() < 0.2 else "miss", "carry:number", intent="followup") for _ in range(80)]
    sigs += [_s("recovered", "carry:password", intent="followup") for _ in range(80)]  # unknown category ignored
    rules = learn.carry_rules(sigs)["followup"]
    assert rules["entity"]["carry"] is True and rules["number"]["carry"] is False
    assert "password" not in rules
    assert "followup" not in learn.recovery_order(sigs)  # carry signals don't count as recovery strategies
