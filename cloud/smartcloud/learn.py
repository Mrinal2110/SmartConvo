"""Learning from scrubbed signals with River (BSD-3, online learning, CPU). Produces *proposals* only:
they go into candidates.json and reach phones only after a person approves them and the pack is signed.

- Recovery order per question type: a Beta posterior per strategy family (how often it fixed a miss),
  ranked by a cautious lower estimate. The phone then tries the best strategies first.
- Confidence thresholds per document type: online logistic regression of "was the answer right"
  on the phone's own confidence; the threshold is the lowest confidence where P(right) >= TARGET.
- Drift: ADWIN on each document type's success stream. A change means "look at this", never an
  automatic update.
"""

from collections import defaultdict

from river import drift, linear_model, optim, proba

from .signals import Signal

TARGET = 0.8      # answers above the threshold should be right at least this often
MIN_EVENTS = 30   # fewer outcomes than this: no proposal for that group


def _family(strategy: str) -> str:
    return strategy.split(":", 1)[0] if strategy else ""


CARRY_CATEGORIES = {"entity", "number", "date", "doc_term", "noun", "topic"}


def carry_rules(signals: list[Signal], min_events: int = MIN_EVENTS) -> dict:
    """Which kinds of words to carry from earlier chat turns into a short follow-up question, per question type.

    QuReTeC idea (Voskarides et al., SIGIR 2020), distant supervision: a carried term counts as useful when
    adding it brings back the passage that was finally verified. The phone tests this itself and sends only
    the term's category (strategy "carry:entity") with recovered = helped, miss = didn't. Never the term.
    """
    arms: dict[str, dict[str, proba.Beta]] = defaultdict(lambda: defaultdict(proba.Beta))
    for s in signals:
        family, _, category = s.strategy.partition(":")
        if family == "carry" and category in CARRY_CATEGORIES and s.kind in ("recovered", "miss"):
            arms[s.intent or "any"][category].update(s.kind == "recovered")
    out = {}
    for intent, by_cat in arms.items():
        rules = {}
        for category, beta in by_cat.items():
            if beta.n_samples < min_events:
                continue
            lower = _beta_quantile(beta, 0.1)
            rules[category] = {"carry": lower >= 0.5, "helps": round(beta.alpha / (beta.alpha + beta.beta), 3),
                               "lower": round(lower, 3), "tries": beta.n_samples}
        if rules:
            out[intent] = rules
    return out


def recovery_order(signals: list[Signal], min_events: int = MIN_EVENTS) -> dict:
    arms: dict[str, dict[str, proba.Beta]] = defaultdict(lambda: defaultdict(proba.Beta))
    for s in signals:
        family = _family(s.strategy)
        if not family or family == "carry" or s.kind not in ("recovered", "miss"):
            continue
        arms[s.intent or "any"][family].update(s.kind == "recovered")
    out = {}
    for intent, by_family in arms.items():
        ranked = []
        for family, beta in by_family.items():
            n = beta.n_samples
            if n < min_events:
                continue
            mean = beta.alpha / (beta.alpha + beta.beta)
            lower = _beta_quantile(beta, 0.1)  # cautious: 90% sure the true rate is above this
            ranked.append({"strategy": family, "success": round(mean, 3), "lower": round(lower, 3), "tries": n})
        if ranked:
            out[intent] = sorted(ranked, key=lambda r: -r["lower"])
    return out


def _beta_quantile(beta: proba.Beta, q: float) -> float:
    lo, hi = 0.0, 1.0
    for _ in range(40):
        mid = (lo + hi) / 2
        if beta.cdf(mid) < q:
            lo = mid
        else:
            hi = mid
    return (lo + hi) / 2


def confidence_thresholds(signals: list[Signal], target: float = TARGET, min_events: int = MIN_EVENTS) -> dict:
    data: dict[str, list[tuple[float, bool]]] = defaultdict(list)
    for s in signals:
        if s.confidence < 0 or s.kind not in ("user_ok", "user_flag", "verify_fail"):
            continue
        for group in (s.doc_kind, "any"):
            data[group].append((s.confidence, s.kind == "user_ok"))
    out = {}
    for group, rows in data.items():
        if len(rows) < min_events:
            continue
        model = linear_model.LogisticRegression(optimizer=optim.SGD(0.5))
        for _ in range(30):  # a few passes: outcomes are few, and one online pass under-fits
            for c, right in rows:
                model.learn_one({"c": c}, right)
        threshold = next((c / 100 for c in range(0, 101) if model.predict_proba_one({"c": c / 100})[True] >= target), None)
        if threshold is not None:
            out[group] = {"min_confidence": threshold, "target": target, "outcomes": len(rows)}
    return out


def drift_report(signals: list[Signal]) -> list[dict]:
    detectors: dict[str, drift.ADWIN] = {}
    flagged: dict[str, float] = {}
    for s in sorted(signals, key=lambda s: s.at):
        if s.kind not in ("recovered", "miss", "user_ok", "user_flag", "verify_fail"):
            continue
        d = detectors.setdefault(s.doc_kind, drift.ADWIN())
        d.update(1.0 if s.kind in ("recovered", "user_ok") else 0.0)
        if d.drift_detected:
            flagged[s.doc_kind] = s.at
    return [{"doc_kind": k, "changed_at": v, "success_now": round(detectors[k].estimation, 3)} for k, v in flagged.items()]
