"""Opt-in usage analytics: one event list for every app (design/analytics.json), stored per event, counted
per day and platform, and the account's first and last seen per platform.

The contract checks run everywhere; the endpoint checks need the Firebase emulators (as test_communities).
"""

import json
import os
import re
import time
from pathlib import Path

import pytest

ROOT = Path(__file__).resolve().parents[2]
emulators = pytest.mark.skipif(not os.environ.get("FIRESTORE_EMULATOR_HOST"), reason="Firebase emulators not running")


def _server_events():
    os.environ.setdefault("SC_FIREBASE_PROJECT", "demo-dore")
    from smartcloud.communities import usage
    return usage


# ------------------------------------------------------------------ one contract

def test_contract_server_and_android_use_the_same_event_names():
    contract = json.loads((ROOT / "design/analytics.json").read_text())
    names = [e["name"] for e in contract["events"]]
    kotlin = (ROOT / "app/src/main/java/app/smartconvo/communities/Event.kt").read_text()
    body = re.search(r"enum class Event \{(.*?);", kotlin, re.S).group(1)
    android = [n.strip().lower() for n in body.split(",") if n.strip()]
    assert names == android, "Android Event enum and design/analytics.json differ"
    assert tuple(names) == _server_events().EVENTS, "server EVENTS and design/analytics.json differ"
    assert tuple(contract["platforms"]) == _server_events().PLATFORMS
    assert all(re.fullmatch(r"[a-z][a-z0-9_]{0,39}", n) for n in names)  # GA4 event name rules


def test_contract_and_server_allow_the_same_props():
    contract = json.loads((ROOT / "design/analytics.json").read_text())
    listed = {e["name"]: {k: tuple(v) for k, v in e["props"].items()} for e in contract["events"] if "props" in e}
    assert listed == _server_events().PROPS
    usage = _server_events()
    assert usage.bad_props("import_success", {"format": "pdf", "pages": "2-5", "scan": "none"}) is None
    assert usage.bad_props("import_success", None) is None
    assert usage.bad_props("import_success", {"name": "salary.pdf"})  # never a file name
    assert usage.bad_props("import_success", {"format": "salary.pdf"})
    assert usage.bad_props("question_answered", {"format": "pdf"})  # events without props take none


def test_windows_events_go_to_ga4_only_when_configured(monkeypatch):
    usage = _server_events()
    sent = []

    class R:
        status_code = 204

    def post(url, params, json, timeout):
        sent.append((url, params, json))
        return R()

    events = [(f"question_answered", time.time())] * 30
    monkeypatch.setattr(usage, "GA4_ID", "")
    assert not usage.forward_ga4("install-1234", "windows", "1.0", events, post=post) and not sent
    monkeypatch.setattr(usage, "GA4_ID", "G-TEST")
    monkeypatch.setattr(usage, "GA4_SECRET", "s3cret")
    assert not usage.forward_ga4("install-1234", "android", "1.0", events, post=post) and not sent  # SDK sends these
    assert usage.forward_ga4("install-1234", "windows", "1.0", events, post=post)
    assert [len(b["events"]) for _, _, b in sent] == [25, 5]
    assert sent[0][1] == {"measurement_id": "G-TEST", "api_secret": "s3cret"}
    assert sent[0][2]["client_id"] == "install-1234"
    assert sent[0][2]["user_properties"]["platform"] == {"value": "windows"}

    def broken(*a, **k):
        raise OSError("offline")
    assert not usage.forward_ga4("install-1234", "windows", "1.0", events, post=broken)


# ------------------------------------------------------------------ endpoint (emulators)

if os.environ.get("FIRESTORE_EMULATOR_HOST"):
    from smartcloud.communities.api import _fs
    from tests.test_communities import Account, env  # noqa: F401  (fixture)


@emulators
def test_usage_is_stored_counted_and_seen(env):
    client, be, _ = env
    person = Account(client, "user")
    now = time.time()
    batch = {"install": "4f1c2a9e-1111-2222-3333-444455556666", "platform": "android", "app_version": "0.9.0",
             "events": [{"name": "beta_opt_in", "at": now}, {"name": "question_answered", "at": now},
                        {"name": "question_answered", "at": now}, {"name": "import_success", "at": 0}]}
    r = person.post("/me/usage", batch)
    assert r.status_code == 202, r.text
    assert r.json() == {"accepted": 4}

    docs = [d.to_dict() for d in be.db.collection("usage").where(filter=_fs().FieldFilter("uid", "==", person.uid)).stream()]
    assert sorted(d["name"] for d in docs) == ["beta_opt_in", "import_success", "question_answered", "question_answered"]
    assert all(d["platform"] == "android" and d["app_version"] == "0.9.0" and "expire_at" in d for d in docs)
    assert all(set(d) == {"uid", "install", "platform", "app_version", "name", "at", "day", "expire_at"} for d in docs)

    day = time.strftime("%Y%m%d", time.gmtime())
    daily = be.db.collection("usage_daily").document(f"{day}_android").get().to_dict()
    assert daily["question_answered"] == 2 and daily["beta_opt_in"] == 1 and daily["import_success"] == 1

    seen = be.db.collection("users").document(person.uid).get().to_dict()["usage"]["android"]
    first = seen["first_seen"]
    assert seen["app_version"] == "0.9.0" and seen["last_seen"] >= first

    # A second batch from Windows: same account, its own platform record; Android's first_seen is kept.
    win = dict(batch, platform="windows", app_version="0.1.0", events=[{"name": "beta_open", "at": now}])
    assert person.post("/me/usage", win).status_code == 202
    assert person.post("/me/usage", dict(batch, events=[{"name": "beta_open", "at": now}])).status_code == 202
    usage = be.db.collection("users").document(person.uid).get().to_dict()["usage"]
    assert set(usage) == {"android", "windows"} and usage["android"]["first_seen"] == first


@emulators
def test_file_facts_are_stored_and_counted(env):
    client, be, _ = env
    person = Account(client, "facts")
    batch = {"install": "abcdef1234", "platform": "android", "app_version": "0.9.5",
             "events": [{"name": "import_success", "props": {"format": "pdf", "pages": "21-100", "scan": "some"}},
                        {"name": "import_failed", "props": {"format": "doc", "reason": "protected"}}]}
    assert person.post("/me/usage", batch).status_code == 202
    docs = {d.to_dict()["name"]: d.to_dict() for d in be.db.collection("usage").where(filter=_fs().FieldFilter("uid", "==", person.uid)).stream()}
    assert docs["import_success"]["props"] == {"format": "pdf", "pages": "21-100", "scan": "some"}
    day = time.strftime("%Y%m%d", time.gmtime())
    daily = be.db.collection("usage_daily").document(f"{day}_android").get().to_dict()
    assert daily["import_success__format__pdf"] >= 1 and daily["import_success__pages__21_100"] >= 1
    assert daily["import_failed__reason__protected"] >= 1
    bad = dict(batch, events=[{"name": "import_success", "props": {"file": "salary.pdf"}}])
    assert person.post("/me/usage", bad).status_code == 422


@emulators
def test_usage_refuses_unknown_names_platforms_and_strangers(env):
    client, _, _ = env
    person = Account(client, "checker")
    ok = {"install": "abcdef12", "platform": "ios", "app_version": "1", "events": [{"name": "beta_open"}]}
    assert person.post("/me/usage", ok).status_code == 202
    assert person.post("/me/usage", dict(ok, events=[{"name": "document_text"}])).status_code == 422
    assert person.post("/me/usage", dict(ok, platform="linux")).status_code == 422
    assert person.post("/me/usage", dict(ok, install="no spaces!")).status_code == 422
    assert person.post("/me/usage", dict(ok, events=[])).status_code == 422
    assert person.post("/me/usage", dict(ok, events=[{"name": "beta_open"}] * 51)).status_code == 422
    assert client.post("/v1/c/me/usage", json=ok).status_code == 401


@emulators
def test_only_moderators_read_the_summary(env):
    client, _, _ = env
    person, mod = Account(client, "reader"), Account(client, "mod", moderator=True)
    person.post("/me/usage", {"install": "abcdef12", "platform": "android", "events": [{"name": "source_open"}]})
    assert person.get("/usage/summary").status_code == 403
    r = mod.get("/usage/summary?days=1")
    assert r.status_code == 200, r.text
    android = [d for d in r.json()["days"] if d["platform"] == "android"]
    assert android and android[0]["events"].get("source_open", 0) >= 1


def test_answer_facts_feed_the_learning_loop_without_questions():
    from smartcloud.communities import usage
    miss = usage.signal_of("install-1234", "question_missing", 1.0,
                           {"step": "table", "recovered": "no", "confidence": "none", "check": "none"})
    assert (miss.kind, miss.question, miss.strategy, miss.intent) == ("miss", "", "table", "table")
    rescued = usage.signal_of("install-1234", "question_answered", 1.0,
                              {"step": "field_or_prose", "recovered": "yes", "confidence": "sure", "check": "passed"})
    assert (rescued.kind, rescued.strategy, rescued.confidence) == ("recovered", "recovered:field_or_prose", 0.9)
    assert usage.signal_of("install-1234", "question_answered", 1.0,
                           {"step": "table", "recovered": "no", "confidence": "sure", "check": "passed"}) is None
    assert usage.bad_props("question_answered", {"step": "table", "recovered": "no"}) is None
    assert usage.bad_props("question_answered", {"question": "anything"})


def test_step_misses_are_counted_not_shown_as_questions():
    from smartcloud import packs
    from smartcloud.communities import usage
    sig = [usage.signal_of(f"install-{i:04d}", "question_missing", 1.0, {"step": "table"}) for i in range(6)]
    out = packs.propose(sig, min_installs=5)
    assert out["unanswered"] == [] and out["missed_steps"] == [{"step": "table", "installs": 6}]


def test_home_settings_defaults_and_bounds():
    from smartcloud.communities import config
    import pytest
    d = config.validate("home", {})
    assert d["page_size"] == 20 and d["hide_after_dp"] == 60 and d["edge_dots"] is False and d["lit_by"] == "visible"
    with pytest.raises(ValueError):
        config.validate("home", {"page_size": 500})
    d = config.validate("home", {"show_ask": False, "pages": 3, "hide_head": "no"})
    assert d["show_ask"] is False and d["pages"] == 3 and d["hide_head"] is True and d["gap_dp"] == 14
    with pytest.raises(ValueError):
        config.validate("home", {"pages": 0})
    assert config.validate("home", {"edge_dots": True, "lit_by": "top"})["lit_by"] == "top"
    assert config.validate("home", {"lit_by": "all"})["lit_by"] == "visible"
    # The 3D deck's settings are gone (Bru 18 Dec): old stored values are dropped.
    d = config.validate("home", {"tilt10": 70, "style": "deck", "camera": 8})
    assert "tilt10" not in d and "style" not in d and "camera" not in d
    with pytest.raises(ValueError):
        config.validate("home", {"card_min_dp": 900})
    # 19 Dec (Bru): LED colours (admin only), file panel sizes, Like-only cards by default.
    d = config.validate("home", {})
    assert d["led_colours"] is True and d["panel_pad_dp"] == 12 and d["tile_dp"] == 46
    assert not (d["show_file"] or d["show_ask"] or d["show_card_keywords"])
    # 20 Dec (round 1): the bulb and Repost replace the heart, bookmark icon on; their animation keys are checked.
    assert d["show_useful"] and d["show_repost"] and d["show_bookmark"] and not d["show_loved"]
    assert d["fx_on"] and d["fx_particles"] == 14 and d["fx_speed"] == 100 and d["fx_tint"] == "ink"
    assert config.validate("home", {"fx_tint": "colour", "fx_hex": "#00ff88"})["fx_hex"] == "#00FF88"
    assert config.validate("home", {"fx_tint": "rainbow", "fx_hex": "red"})["fx_tint"] == "ink"
    with pytest.raises(ValueError):
        config.validate("home", {"fx_speed": 20})
    with pytest.raises(ValueError):
        config.validate("home", {"fx_particles": 99})
    # Free/Premium gate: off unless an admin turns it on (Master, 20 Dec).
    assert config.validate("switches", {})["premium_gate"] is False
    assert config.validate("switches", {"premium_gate": True})["premium_gate"] is True
    with pytest.raises(ValueError):
        config.validate("home", {"tile_dp": 200})
    # 19 Dec (Master): full-width posts with lines by default; boxes on request.
    assert d["post_box"] == "lines" and config.validate("home", {"post_box": "boxes"})["post_box"] == "boxes"
    with pytest.raises(ValueError):
        config.validate("deck", {})


def test_ink_button_settings_are_checked():
    from smartcloud.communities import config
    v = config.validate("ink_button", {"allow_usernames": ["@Master", "master", "x", "ok.name_1"], "label": "  dore AI ", "style": "neon"})
    assert v["allow_usernames"] == ["master", "ok.name_1"] and v["label"] == "dore" and v["style"] == "ink"
    import pytest
    with pytest.raises(ValueError):
        config.validate("ink_button", {"open_ms": 50})


def test_motion_settings_are_checked():
    from smartcloud.communities import config
    import pytest
    v = config.validate("motion", {"type_on": False, "type_lps": 60})
    assert v["type_on"] is False and v["type_lps"] == 60 and v["space_lines"] is True and v["type_max_ms"] == 1800
    for bad in ({"type_lps": 500}, {"hide_btn_ms": 0}, {"plane_close_ms": 9000}):
        with pytest.raises(ValueError):
            config.validate("motion", bad)
    assert config.validate("ink_button", {})["scramble_ms"] == 70
    with pytest.raises(ValueError):
        config.validate("ink_button", {"scramble_ms": 5})
    assert config.validate("home", {})["file_dots"] is True
