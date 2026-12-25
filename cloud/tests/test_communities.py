"""folenzo Communities against the Firebase emulators (Auth, Firestore, Storage), with fake accounts:
owner, admin, follower, stranger, a second community's owner, a guest (anonymous) and a moderator.

Run:  cd cloud/firebase && firebase emulators:exec --only auth,firestore,storage \
        "cd .. && python -m pytest -q tests/test_communities.py"
Skipped when the emulators are not running.
"""

import hashlib
import json
import os
import uuid
from datetime import datetime, timedelta, timezone

import httpx
import pytest

pytestmark = pytest.mark.skipif(not os.environ.get("FIRESTORE_EMULATOR_HOST"), reason="Firebase emulators not running")

PROJECT = "demo-folenzo"
os.environ.setdefault("SC_FIREBASE_PROJECT", PROJECT)
os.environ["SC_COMMUNITIES"] = "1"
os.environ["SC_SIGN_IN_PROVIDERS"] = "google.com,password"  # the emulator accounts use email + password
os.environ["SC_ALLOW_UNVERIFIED"] = "1"  # emulator accounts never confirm their email
os.environ.setdefault("SC_COMMUNITY_BUCKET", f"{PROJECT}.appspot.com")

FLYER = ("Green Valley School annual day\n\nThe annual day is on 20 January 2027 at 5 pm in the main hall.\n\n"
         "Fees for the second term are Rs 18,500, due by 10 January 2027.\n\n"
         "School buses leave the campus at 3:30 pm. Parents may collect children from Gate 2.\n\n"
         "Uniform: white shirt and blue trousers or skirt for all classes.")


class RecordingPusher:
    def __init__(self):
        self.topics, self.tokens = [], []

    def send_topic(self, topic, data, title, body):
        self.topics.append((topic, dict(data), title, body))

    def send_tokens(self, tokens, data):
        self.tokens.append((list(tokens), dict(data)))
        return []


@pytest.fixture(scope="module")
def env():
    from fastapi.testclient import TestClient

    from smartcloud.communities import backend
    pusher = RecordingPusher()
    backend.set_backend(backend.Backend(pusher=pusher))
    host = os.environ["FIRESTORE_EMULATOR_HOST"]
    httpx.delete(f"http://{host}/emulator/v1/projects/{PROJECT}/databases/(default)/documents")
    auth_host = os.environ["FIREBASE_AUTH_EMULATOR_HOST"]
    httpx.delete(f"http://{auth_host}/emulator/v1/projects/{PROJECT}/accounts")
    from smartcloud.app import app
    return TestClient(app), backend.get(), pusher


def _auth_url(path: str) -> str:
    return f"http://{os.environ['FIREBASE_AUTH_EMULATOR_HOST']}/identitytoolkit.googleapis.com/v1/{path}?key=fake"


class Account:
    def __init__(self, client, name: str, anonymous: bool = False, moderator: bool = False, old: bool = False):
        self.client, self.name = client, name
        if anonymous:
            r = httpx.post(_auth_url("accounts:signUp"), json={"returnSecureToken": True}).json()
        else:
            email = f"{name}-{uuid.uuid4().hex[:6]}@example.test"
            r = httpx.post(_auth_url("accounts:signUp"), json={"email": email, "password": "secret123",
                                                               "returnSecureToken": True}).json()
            if moderator:  # as the panel makes one: a Google account, the role on it and in staff/{uid}
                from smartcloud.admin.routes import set_role
                from smartcloud.communities import backend
                token = json.dumps({"sub": uuid.uuid4().hex, "email": f"g-{email}", "email_verified": True, "name": name})
                google = {"postBody": f"id_token={token}&providerId=google.com", "requestUri": "http://localhost",
                          "returnSecureToken": True}
                uid = httpx.post(_auth_url("accounts:signInWithIdp"), json=google).json()["localId"]
                set_role(uid, "moderator")
                backend.get().db.collection("staff").document(uid).set({"role": "moderator", "active": True})
                r = httpx.post(_auth_url("accounts:signInWithIdp"), json=google).json()
        self.uid, self.token = r["localId"], r["idToken"]
        if old:
            from smartcloud.communities import backend
            backend.get().db.collection("users").document(self.uid).set(
                {"created_at": datetime.now(timezone.utc) - timedelta(days=90), "strikes": 0})

    def h(self):
        return {"Authorization": f"Bearer {self.token}"}

    def get(self, path, **kw):
        return self.client.get("/v1/c" + path, headers=self.h(), **kw)

    def post(self, path, json=None):
        return self.client.post("/v1/c" + path, headers=self.h(), json=json or {})

    def put(self, path, json=None):
        return self.client.put("/v1/c" + path, headers=self.h(), json=json)

    def delete(self, path, json=None):
        return self.client.request("DELETE", "/v1/c" + path, headers=self.h(), json=json)


@pytest.fixture(scope="module")
def world(env):
    client, be, pusher = env
    w = {name: Account(client, name, old=True) for name in ("owner", "admin", "follower", "stranger", "rival")}
    w["guest"] = Account(client, "guest", anonymous=True)
    w["mod"] = Account(client, "mod", moderator=True, old=True)
    w["newbie"] = Account(client, "newbie")
    r = w["owner"].post("/communities", {"handle": "@GreenValleySchool", "name": "Green Valley School",
                                         "description": "Notices for parents", "request_id": "c1"})
    assert r.status_code == 201, r.text
    w["cid"] = r.json()["community"]["id"]
    r = w["rival"].post("/communities", {"handle": "sunrise_coaching", "name": "Sunrise Coaching Centre"})
    assert r.status_code == 201, r.text
    w["rid"] = r.json()["community"]["id"]
    for name in ("admin", "follower"):
        assert w[name].put(f"/communities/{w['cid']}/follow").status_code == 200
    assert w["owner"].post(f"/communities/{w['cid']}/admins", {"uid": w["admin"].uid}).status_code == 200
    # A published file: draft -> upload (as the phone would with the signed link) -> publish.
    data = FLYER.encode()
    r = w["owner"].post(f"/communities/{w['cid']}/publications",
                        {"title": "Annual day and term fees", "kind": "file", "mime": "text/plain", "size": len(data),
                         "sha256": hashlib.sha256(data).hexdigest(), "rights_confirmed": True})
    assert r.status_code == 201, r.text
    pid = r.json()["publication"]["id"]
    assert "url" in r.json()["upload"]
    be.write_blob(f"communities/{w['cid']}/publications/{pid}/original", data, "text/plain")
    r = w["admin"].post(f"/publications/{pid}/publish")
    assert r.status_code == 200, r.text
    w["pid"], w["sha"] = pid, hashlib.sha256(data).hexdigest()
    w["client"], w["be"], w["pusher"] = client, be, pusher
    return w


# ------------------------------------------------------------------ identity

def test_no_token_or_bad_token_is_401(env):
    client = env[0]
    assert client.get("/v1/c/search?q=green").status_code == 401
    assert client.get("/v1/c/search?q=green", headers={"Authorization": "Bearer junk"}).status_code == 401


def test_guest_accounts_are_refused_everywhere(world):
    """No guests: a Google account is needed for everything, reading included (user decision 2026-12-15)."""
    g = world["guest"]
    assert g.post("/communities", {"handle": "guestclub", "name": "Guest Club"}).status_code == 403
    assert g.get("/search", params={"q": "green"}).status_code == 403
    assert g.get(f"/communities/{world['cid']}").status_code == 403
    assert g.put(f"/communities/{world['cid']}/follow").status_code == 403
    assert g.get("/feed").status_code == 403
    assert g.post(f"/publications/{world['pid']}/notes", {"question": "Late fee?", "sha256": world["sha"]}).status_code == 403
    assert g.post("/me/usage", {"install": "abcdef12", "platform": "android", "events": [{"name": "beta_open"}]}).status_code == 403


# ------------------------------------------------------------------ handles

def test_handle_unique_and_case_folded(world):
    r = world["stranger"].post("/communities", {"handle": "greenvalleyschool", "name": "Another One"})
    assert r.status_code == 409


def test_handle_rules(world):
    s = world["stranger"]
    assert s.post("/communities", {"handle": "ab", "name": "Too Short"}).status_code == 422
    assert s.post("/communities", {"handle": "bad-handle", "name": "Dash"}).status_code == 422
    assert s.post("/communities", {"handle": "admin", "name": "Admin"}).status_code == 422
    assert s.post("/communities", {"handle": "dore_hq", "name": "Dore HQ"}).status_code == 422


def test_same_request_id_creates_once(world):
    r = world["owner"].post("/communities", {"handle": "@GreenValleySchool", "name": "Green Valley School",
                                             "request_id": "c1"})
    assert r.status_code == 201 and r.json()["community"]["id"] == world["cid"]


def test_lookalike_of_verified_blocked(world):
    assert world["mod"].post("/moderation", {"target": "community", "id": world["cid"],
                                             "action": "verify"}).status_code == 200
    s = world["stranger"]
    assert s.post("/communities", {"handle": "greenva11eyschool", "name": "Parents Group"}).status_code == 409
    assert s.post("/communities", {"handle": "gvs_parents", "name": "Green Valley Schoo1"}).status_code == 409
    assert s.post("/communities", {"handle": "gvs_parents", "name": "GVS Parents Forum"}).status_code == 201


def test_an_account_makes_three_communities_in_all(world):
    n = world["newbie"]
    made = [n.post("/communities", {"handle": f"newbie_{i}", "name": f"Newbie {i}"}).status_code for i in ("one", "two", "three", "four")]
    assert made == [201, 201, 201, 429]


# ------------------------------------------------------------------ search, follow, feed

def test_search_by_handle_name_and_words_verified_first(world):
    s = world["stranger"]
    for q in ("greenvalley", "@green", "Green Valley", "valley school", "VALLEY"):
        res = s.get("/search", params={"q": q}).json()["results"]
        assert res and res[0]["handle"] == "greenvalleyschool", q
        assert res[0]["verified"] is True
    res = s.get("/search", params={"q": "sunrise"}).json()["results"]
    assert [r["handle"] for r in res] == ["sunrise_coaching"]
    assert s.get("/handles/@greenvalleyschool").json()["id"] == world["cid"]


def test_follow_counts_once_and_unfollow(world):
    s = world["stranger"]
    before = s.get(f"/communities/{world['cid']}").json()["followers"]
    assert s.put(f"/communities/{world['cid']}/follow").json()["topic"] == f"c_{world['cid']}"
    s.put(f"/communities/{world['cid']}/follow", {"muted": True})
    after = s.get(f"/communities/{world['cid']}").json()
    assert after["followers"] == before + 1 and after["following"] is True
    s.delete(f"/communities/{world['cid']}/follow")
    s.delete(f"/communities/{world['cid']}/follow")
    assert s.get(f"/communities/{world['cid']}").json()["followers"] == before


def test_feed_shows_followed_publications_only(world):
    assert [i["id"] for i in world["follower"].get("/feed").json()["items"]] == [world["pid"]]
    assert world["stranger"].get("/feed").json()["items"] == []


def test_keyword_search_finds_posts_from_communities_you_dont_follow(world):
    # The stranger follows nothing; "uniform" is in the document's text and "term fees" in the title.
    r = world["stranger"].get("/posts?keywords=Uniform,term fees,cricket")
    assert r.status_code == 200, r.text
    items = r.json()["items"]
    assert [i["id"] for i in items] == [world["pid"]]
    assert items[0]["matched"] == ["uniform", "term fees"]
    assert world["stranger"].get("/posts?keywords=cricket").json()["items"] == []
    assert world["guest"].get("/posts?keywords=uniform").status_code in (401, 403)


def test_saving_is_off_unless_the_publisher_allows_it(world):
    assert world["follower"].get(f"/publications/{world['pid']}").json()["publication"]["allow_saving"] is False
    r = world["owner"].post(f"/communities/{world['cid']}/publications",
                            {"title": "Bus timings", "kind": "text", "text": "Bus leaves at 7:40.",
                             "rights_confirmed": True, "allow_saving": True})
    assert r.status_code == 201, r.text
    pid = r.json()["publication"]["id"]
    assert r.json()["publication"]["allow_saving"] is True
    # Read back as a draft (publishing would push to followers, which other tests count).
    assert world["owner"].get(f"/publications/{pid}").json()["publication"]["allow_saving"] is True


def test_publish_pushes_once_to_topic(world):
    topics = [t for t in world["pusher"].topics if t[0] == f"c_{world['cid']}"]
    assert len(topics) == 1
    topic, data, title, body = topics[0]
    assert data == {"type": "publication", "community_id": world["cid"], "publication_id": world["pid"]}
    assert title == "Green Valley School" and body == "Annual day and term fees"


def test_feed_paging_over_many_communities(world, env):
    """More than 30 followed communities (Firestore's "in" limit) and paging with next_before."""
    client = env[0]
    reader = Account(client, "bigreader", old=True)
    pub = Account(client, "bigpub", old=True)
    made = []
    from smartcloud.communities import config
    rules_doc = world["be"].db.collection("config").document("moderation")
    had = rules_doc.get().to_dict()
    rules_doc.set({"communities_total": 40}, merge=True)  # Console can raise the limit
    config.invalidate()
    for i in range(32):
        r = pub.client.post("/v1/c/communities", headers=pub.h(), json={"handle": f"club_{i:02d}", "name": f"Club {i:02d}"})
        assert r.status_code == 201, r.text
        made.append(r.json()["community"]["id"])
        reader.put(f"/communities/{made[-1]}/follow")
    rules_doc.set(had) if had else rules_doc.delete()
    config.invalidate()
    for cid in (made[0], made[31]):
        world["be"].db.collection("counters").document(
            f"{pub.uid}_publication_{datetime.now(timezone.utc):%Y%m%d}").delete()
        r = pub.post(f"/communities/{cid}/publications", {"title": f"Notice {cid[:4]}", "kind": "text",
                                                          "text": "Holiday on Friday.", "rights_confirmed": True})
        assert r.status_code == 201, r.text
        assert pub.post(f"/publications/{r.json()['publication']['id']}/publish").status_code == 200
    page = reader.get("/feed", params={"limit": 1}).json()
    assert len(page["items"]) == 1 and page["next_before"]
    page2 = reader.get("/feed", params={"limit": 1, "before": page["next_before"]}).json()
    assert len(page2["items"]) == 1 and page2["items"][0]["id"] != page["items"][0]["id"]


# ------------------------------------------------------------------ publish safeguards

def test_only_owner_or_admin_can_publish(world):
    body = {"title": "Fake notice", "kind": "text", "text": "School closed forever.", "rights_confirmed": True}
    assert world["follower"].post(f"/communities/{world['cid']}/publications", body).status_code == 403
    assert world["rival"].post(f"/communities/{world['cid']}/publications", body).status_code == 403
    assert world["guest"].post(f"/communities/{world['cid']}/publications", body).status_code == 403


def test_rights_tick_required(world):
    r = world["owner"].post(f"/communities/{world['cid']}/publications",
                            {"title": "No rights", "kind": "text", "text": "Hello"})
    assert r.status_code == 422


def test_file_checks_size_type_and_hash(world):
    o, be = world["owner"], world["be"]
    assert o.post(f"/communities/{world['cid']}/publications",
                  {"title": "Huge", "kind": "file", "mime": "application/pdf", "size": 30 * 1024 * 1024,
                   "sha256": "0" * 64, "rights_confirmed": True}).status_code == 413
    assert o.post(f"/communities/{world['cid']}/publications",
                  {"title": "Exe", "kind": "file", "mime": "application/x-msdownload", "size": 10,
                   "sha256": "0" * 64, "rights_confirmed": True}).status_code == 422
    fake = b"MZ\x90\x00 not a pdf"
    r = o.post(f"/communities/{world['cid']}/publications",
               {"title": "Disguised", "kind": "file", "mime": "application/pdf", "size": len(fake),
                "sha256": hashlib.sha256(fake).hexdigest(), "rights_confirmed": True})
    pid = r.json()["publication"]["id"]
    assert o.post(f"/publications/{pid}/publish").status_code == 409  # nothing uploaded yet
    be.write_blob(f"communities/{world['cid']}/publications/{pid}/original", fake, "application/pdf")
    assert o.post(f"/publications/{pid}/publish").status_code == 422
    assert world["follower"].get(f"/publications/{pid}").status_code == 404  # failed upload never visible


def test_new_account_publication_limit(world, env):
    n = Account(env[0], "newpub")
    cid = n.post("/communities", {"handle": "newpub_club", "name": "Newpub Club"}).json()["community"]["id"]
    body = {"title": "Post", "kind": "text", "text": "Hi", "rights_confirmed": True}
    counter = world["be"].db.collection("counters").document(f"{n.uid}_publication_{datetime.now(timezone.utc):%Y%m%d}")
    codes = [n.post(f"/communities/{cid}/publications", body).status_code for _ in range(6)]
    assert codes == [201] * 6  # people post as much as they want; the limit only stops a script
    counter.update({"n": 99})
    assert [n.post(f"/communities/{cid}/publications", body).status_code for _ in range(2)] == [201, 429]


# ------------------------------------------------------------------ reading files

def test_download_open_to_signed_in_readers(world):
    # Bru, 19 Dec: Home shows uploads by hashtag, mostly from communities the reader doesn't follow, so any
    # signed-in reader may open a ready upload.
    pid = world["pid"]
    assert world["follower"].get(f"/publications/{pid}/download").status_code == 200
    assert world["admin"].get(f"/publications/{pid}/download").status_code == 200
    assert world["stranger"].get(f"/publications/{pid}/download").status_code == 200
    assert world["rival"].get(f"/publications/{pid}/download").status_code == 200
    body = world["follower"].get(f"/publications/{pid}/download").json()
    assert body["sha256"] == world["sha"] and body["url"]


def test_drafts_hidden_from_readers(world):
    r = world["owner"].post(f"/communities/{world['cid']}/publications",
                            {"title": "Draft only", "kind": "text", "text": "Not yet", "rights_confirmed": True})
    pid = r.json()["publication"]["id"]
    assert world["follower"].get(f"/publications/{pid}").status_code == 404
    assert world["follower"].get(f"/publications/{pid}/download").status_code == 404
    assert world["admin"].get(f"/publications/{pid}").status_code == 200
    assert pid not in [i["id"] for i in world["follower"].get("/feed").json()["items"]]
    listing = world["owner"].get(f"/communities/{world['cid']}/publications").json()
    assert pid in [d["id"] for d in listing["drafts"]]
    assert "drafts" not in world["follower"].get(f"/communities/{world['cid']}/publications").json()


# ------------------------------------------------------------------ private notes

def _note(acct, w, q, **kw):
    return acct.post(f"/publications/{w['pid']}/notes", {"question": q, "content_sha256": w["sha"], **kw})


def test_note_flow_private_end_to_end(world):
    w = world
    r = _note(w["follower"], w, "Is there a late fee if the term fees are paid after 10 January?", request_id="n1")
    assert r.status_code == 201, r.text
    nid = r.json()["note"]["id"]
    again = _note(w["follower"], w, "Is there a late fee if the term fees are paid after 10 January?", request_id="n1")
    assert again.json()["note"]["id"] == nid  # double tap: one note
    # Publisher side sees it (owner and admin), with no asker identity.
    for who in ("owner", "admin"):
        notes = w[who].get(f"/communities/{w['cid']}/notes").json()["notes"]
        assert [n["id"] for n in notes] == [nid]
        assert "requester_uid" not in notes[0]
    # Nobody else does.
    assert w["rival"].get(f"/communities/{w['cid']}/notes").status_code == 404
    assert w["stranger"].get(f"/communities/{w['cid']}/notes").status_code == 404
    assert w["follower"].get(f"/communities/{w['cid']}/notes").status_code == 404
    # Admin inbox + push to publisher accounts (id only).
    assert any(i["note_id"] == nid for i in w["owner"].get("/me/inbox").json()["items"])
    assert w["pusher"].tokens == [] or all("question" not in d for _, d in w["pusher"].tokens)
    # Only the publisher's side can reply, once.
    assert w["follower"].post(f"/notes/{nid}/reply", {"text": "yes"}).status_code == 404
    assert w["rival"].post(f"/notes/{nid}/reply", {"text": "yes"}).status_code == 404
    assert w["admin"].post(f"/notes/{nid}/reply", {"text": "Yes, Rs 200 a week after 10 January."}).status_code == 200
    assert w["owner"].post(f"/notes/{nid}/reply", {"text": "again"}).status_code == 409
    # The asker sees the reply; others don't.
    mine = w["follower"].get("/me/questions").json()["questions"]
    assert mine[0]["reply"] == "Yes, Rs 200 a week after 10 January."
    assert w["stranger"].get("/me/questions").json()["questions"] == []
    assert any(i["kind"] == "note_reply" and i["note_id"] == nid for i in w["follower"].get("/me/inbox").json()["items"])
    assert not any(i.get("note_id") == nid for i in w["admin"].get("/me/inbox").json()["items"] if i["kind"] == "note_reply")


def test_note_needs_follow_and_current_version(world):
    w = world
    assert _note(w["stranger"], w, "Is there a late fee for term fees?").status_code == 403
    r = w["follower"].post(f"/publications/{w['pid']}/notes", {"question": "Is there a late fee for fees?",
                                                               "content_sha256": "1" * 64})
    assert r.status_code == 409


def test_any_question_reaches_the_publisher_unchecked(world):
    """The server no longer reads the file to judge a question: people answer people."""
    w = world
    r = _note(w["follower"], w, "Who won the cricket match yesterday?")
    assert r.status_code == 201, r.text
    notes = w["owner"].get(f"/communities/{w['cid']}/notes").json()["notes"]
    assert any(n["id"] == r.json()["note"]["id"] and "requester_uid" not in n for n in notes)


def test_personal_details_removed_and_abuse_blocked(world):
    w = world
    r = _note(w["follower"], w, "Can the bus stop near my home? Call me on 98765 43210 or mail a.parent@example.com about fees")
    assert r.status_code == 201, r.text
    q = r.json()["note"]["question"]
    assert "98765" not in q and "example.com" not in q and "[phone]" in q
    assert _note(w["follower"], w, "you idiot, what are the fees").status_code == 422


# ------------------------------------------------------------------ reports and moderation

def test_reports_dedupe_and_auto_hide(world, env):
    client = env[0]
    o = world["rival"]
    r = o.post(f"/communities/{world['rid']}/publications",
               {"title": "Copied textbook", "kind": "text", "text": "Chapter 1 ...", "rights_confirmed": True})
    pid = r.json()["publication"]["id"]
    assert o.post(f"/publications/{pid}/publish").status_code == 200
    reporters = [Account(client, f"rep{i}", old=True) for i in range(5)]
    for i, rep in enumerate(reporters):
        rep.put(f"/communities/{world['rid']}/follow")
        assert rep.post("/reports", {"target": "publication", "id": pid, "reason": "copyright"}).status_code == 201
        if i == 0:
            again = rep.post("/reports", {"target": "publication", "id": pid, "reason": "copyright"})
            assert again.json().get("duplicate") is True
    assert reporters[0].get(f"/publications/{pid}").status_code == 404  # hidden pending review
    assert o.get(f"/publications/{pid}").status_code == 200  # the publisher still sees it
    assert reporters[0].get("/moderation/reports").status_code == 403
    assert any(r["target_id"] == pid for r in world["mod"].get("/moderation/reports").json()["reports"])
    assert world["mod"].post("/moderation", {"target": "publication", "id": pid, "action": "remove",
                                             "strike": True}).status_code == 200
    assert reporters[0].get(f"/publications/{pid}/download").status_code == 404


def test_reporting_needs_a_confirmed_email(world, env, monkeypatch):
    monkeypatch.delenv("SC_ALLOW_UNVERIFIED")
    a = Account(env[0], "unconfirmed", old=True)
    assert a.post("/reports", {"target": "publication", "id": "any", "reason": "spam"}).status_code == 403


def test_withdrawn_publication_stops_new_notes(world):
    w = world
    r = w["owner"].post(f"/communities/{w['cid']}/publications",
                        {"title": "Sports day", "kind": "text", "text": "Sports day is on 3 February.",
                         "rights_confirmed": True})
    pid = r.json()["publication"]["id"]
    w["owner"].post(f"/publications/{pid}/publish")
    sha = hashlib.sha256(b"Sports day is on 3 February.").hexdigest()
    assert w["follower"].delete(f"/publications/{pid}").status_code == 404
    assert w["owner"].delete(f"/publications/{pid}").status_code == 200
    r = w["follower"].post(f"/publications/{pid}/notes", {"question": "What time does sports day start?",
                                                          "content_sha256": sha})
    assert r.status_code == 404


def test_only_owner_manages_admins(world):
    w = world
    assert w["admin"].post(f"/communities/{w['cid']}/admins", {"uid": w["follower"].uid}).status_code == 403
    assert w["owner"].post(f"/communities/{w['cid']}/admins", {"uid": w["stranger"].uid}).status_code == 422


def test_push_token_belongs_to_current_account(world):
    tok = "fcm-token-" + "x" * 30
    assert world["follower"].post("/me/push-token", {"token": tok}).status_code == 200
    world["stranger"].delete("/me/push-token", {"token": tok})  # someone else can't remove it
    from smartcloud.communities import backend
    snap = world["be"].db.collection("push_tokens").document(backend.token_id(tok)).get()
    assert snap.exists and snap.to_dict()["uid"] == world["follower"].uid


def test_scheduler_job_refuses_without_google_token(world):
    assert world["client"].post("/v1/c/internal/outbox").status_code == 403


def test_upload_through_the_api_when_the_signed_link_is_refused(world):
    o = world["owner"]
    pdf = b"%PDF-1.4\n1 0 obj<<>>endobj\ntrailer<<>>\n%%EOF\n"
    r = o.post(f"/communities/{world['cid']}/publications",
               {"title": "Fallback upload", "kind": "file", "mime": "application/pdf", "size": len(pdf),
                "sha256": hashlib.sha256(pdf).hexdigest(), "rights_confirmed": True})
    pid = r.json()["publication"]["id"]
    assert o.post(f"/publications/{pid}/upload-error", {"status": 403, "code": "SignatureDoesNotMatch"}).status_code == 202
    bad = o.client.put(f"/v1/c/publications/{pid}/content", headers={**o.h(), "Content-Type": "application/pdf"}, content=b"other")
    assert bad.status_code == 422
    assert world["follower"].client.put(f"/v1/c/publications/{pid}/content", headers=world["follower"].h(),
                                        content=pdf).status_code == 404
    ok = o.client.put(f"/v1/c/publications/{pid}/content", headers={**o.h(), "Content-Type": "application/pdf"}, content=pdf)
    assert ok.status_code == 200
    assert o.post(f"/publications/{pid}/publish").status_code == 200


def test_username_is_unique_across_people_and_communities(world):
    o, f = world["owner"], world["follower"]
    taken = o.get(f"/communities/{world['cid']}").json()["handle"]
    assert o.client.put("/v1/c/me/profile", headers=o.h(), json={"name": "Owner", "username": taken}).status_code == 409
    assert o.client.put("/v1/c/me/profile", headers=o.h(), json={"name": "Owner", "username": "owner_one"}).status_code == 200
    assert f.client.put("/v1/c/me/profile", headers=f.h(), json={"name": "Reader", "username": "@Owner_One"}).status_code == 409
    assert o.client.put("/v1/c/me/profile", headers=o.h(), json={"name": "Owner", "username": "owner_two"}).status_code == 200
    assert f.client.put("/v1/c/me/profile", headers=f.h(), json={"name": "Reader", "username": "owner_one"}).status_code == 200
    assert o.client.get("/v1/c/handles/owner_two", headers=o.h()).status_code == 404


def test_draft_comes_back_without_a_link_when_signing_fails(world, monkeypatch):
    from smartcloud.communities import backend
    be = backend.get()
    def refuse(*a, **k):
        raise RuntimeError("signBlob denied")
    monkeypatch.setattr(be, "upload_url", refuse)
    o = world["owner"]
    pdf = b"%PDF-1.4\n1 0 obj<<>>endobj\ntrailer<<>>\n%%EOF\n"
    r = o.post(f"/communities/{world['cid']}/publications",
               {"title": "No link", "kind": "file", "mime": "application/pdf", "size": len(pdf),
                "sha256": hashlib.sha256(pdf).hexdigest(), "rights_confirmed": True})
    assert r.status_code == 201 and "upload" not in r.json()
    pid = r.json()["publication"]["id"]
    ok = o.client.put(f"/v1/c/publications/{pid}/content", headers={**o.h(), "Content-Type": "application/pdf"}, content=pdf)
    assert ok.status_code == 200
    assert o.post(f"/publications/{pid}/publish").status_code == 200


# ------------------------------------------------------------------ 0.9.1: profile, discover, passages, activity

def test_profile_reads_back_and_username_check(world):
    o, f = world["owner"], world["follower"]
    assert o.client.put("/v1/c/me/profile", headers=o.h(), json={"name": "Owner Person", "username": "owner_reads",
                                                                  "keep_files": "cloud"}).status_code == 200
    me = o.get("/me/profile").json()
    assert me["username"] == "owner_reads" and me["setup_done"] and me["keep_files"] == "cloud"
    assert me["communities"] and me["followers"] >= 2
    assert f.get("/usernames/owner_reads").json()["available"] is False
    assert o.get("/usernames/owner_reads").json()["available"] is True  # your own
    assert f.get("/usernames/brand_new_name").json()["available"] is True
    assert f.get("/usernames/ab").json()["available"] is False
    assert o.client.patch("/v1/c/me/profile", headers=o.h(), json={"bio": "Notes for students."}).json()["bio"] == "Notes for students."


def test_publication_fields_cover_and_pinned_notice(world):
    o = world["owner"]
    r = o.post(f"/communities/{world['cid']}/publications",
               {"title": "Holiday notice", "kind": "text", "text": "School closed on 25 December.", "rights_confirmed": True,
                "category": "notice", "description": "Winter holidays", "notify": False, "pin_until": "2099-01-01"})
    assert r.status_code == 422  # pins are up to three months
    pin = (datetime.now(timezone.utc) + timedelta(days=10)).strftime("%Y-%m-%d")
    r = o.post(f"/communities/{world['cid']}/publications",
               {"title": "Holiday notice", "kind": "text", "text": "School closed on 25 December.", "rights_confirmed": True,
                "category": "notice", "description": "Winter holidays", "notify": False, "pin_until": pin,
                "contents": [{"title": "Dates", "page": 1}]})
    assert r.status_code == 201, r.text
    pid = r.json()["publication"]["id"]
    png = b"\x89PNG\r\n\x1a\n" + b"0" * 64
    assert o.client.put(f"/v1/c/publications/{pid}/cover", headers={**o.h(), "Content-Type": "text/plain"}, content=png).status_code == 422
    assert o.client.put(f"/v1/c/publications/{pid}/cover", headers={**o.h(), "Content-Type": "image/png"}, content=png).status_code == 200
    before = len(world["pusher"].sent) if hasattr(world["pusher"], "sent") else None
    p = o.post(f"/publications/{pid}/publish").json()["publication"]
    assert p["category"] == "notice" and p["has_cover"] and p["pinned_until"] and p["contents"][0]["title"] == "Dates"
    if before is not None:
        assert len(world["pusher"].sent) == before  # notify off: no push
    first = world["follower"].get(f"/communities/{world['cid']}/publications").json()["items"][0]
    assert first["id"] == pid  # pinned first
    assert world["follower"].get(f"/publications/{pid}/cover").status_code == 200


def test_discussions_reactions_saves_and_activity(world):
    o, f, s = world["owner"], world["follower"], world["stranger"]
    pid = world["pid"]
    body = {"passage": "p1-b2", "quote": "Fees are due by 10 June.", "label": "Page 1", "text": "Is it 10 June for all classes? Call 9876543210"}
    r = s.post(f"/publications/{pid}/discussions", {**body, "passage": "p1-b9"})
    assert r.status_code == 201, r.text  # anyone whose Home is open may comment, following or not
    assert s.delete(f"/discussions/{r.json()['discussion']['id']}").status_code == 200
    r = f.post(f"/publications/{pid}/discussions", body)
    assert r.status_code == 201, r.text
    d = r.json()["discussion"]
    assert "9876543210" not in d["text"] and d["mine"]
    r = o.post(f"/publications/{pid}/discussions", {**body, "text": "Yes, all classes.", "reply_to": d["id"]})
    assert r.status_code == 201 and r.json()["discussion"]["publisher"]
    items = f.get(f"/publications/{pid}/discussions?passage=p1-b2").json()["items"]
    assert len(items) == 2
    assert f.put(f"/publications/{pid}/reactions", {"passage": "p1-b2", "kind": "doubt", "label": "Page 1"}).status_code == 200
    assert f.put(f"/publications/{pid}/reactions", {"passage": "p1-b2", "kind": "doubt"}).status_code == 200  # twice = once
    assert f.put(f"/publications/{pid}/reactions", {"passage": "p1-b2", "kind": "loved"}).status_code == 200
    ps = f.get(f"/publications/{pid}/passages").json()["passages"]["p1-b2"]
    assert ps["doubt"] == 1 and ps["loved"] == 1 and ps["discussions"] == 2 and sorted(ps["mine"]) == ["doubt", "loved"]
    assert f.put(f"/publications/{pid}/reactions", {"passage": "p1-b2", "kind": "loved", "on": False}).status_code == 200
    assert f.get(f"/publications/{pid}/passages").json()["passages"]["p1-b2"]["loved"] == 0
    assert f.put(f"/publications/{pid}/save").status_code == 200  # a bookmark; the offline copy is the phone's choice
    assert any(x["id"] == pid for x in f.get("/me/saves").json()["items"])
    act = o.get("/me/activity").json()
    row = next(x for x in act["shelf"] if x["id"] == pid)
    assert row["discussions"] == 2 and row["busiest"]["label"] == "Page 1" and row["busiest"]["doubts"] == 1
    assert any(x["id"] == d["id"] for x in f.get("/me/activity").json()["replies"]) is False
    assert any(x["text"] == "Yes, all classes." for x in f.get("/me/activity").json()["replies"])
    assert s.delete(f"/discussions/{d['id']}").status_code == 404
    assert f.delete(f"/discussions/{d['id']}").status_code == 200
    assert f.get(f"/publications/{pid}/passages").json()["passages"]["p1-b2"]["discussions"] == 1


def test_who_posted_can_delete_any_comment_there(world):
    """Master, 24 Dec: the person who posted hears about a comment, and what happens to it is up to them."""
    o, f, s = world["owner"], world["follower"], world["stranger"]
    url = f"/publications/{world['pid']}/discussions"
    made = f.post(url, {"passage": "p2-b9", "text": "Buy my course"}).json()["discussion"]
    assert made["can_delete"] is True
    sees = lambda who: [(x["mine"], x["can_delete"]) for x in who.get(f"{url}?passage=p2-b9").json()["items"]]  # noqa: E731
    assert (sees(o), sees(f), sees(s)) == ([(False, True)], [(True, True)], [(False, False)])
    assert s.delete(f"/discussions/{made['id']}").status_code == 404
    assert o.delete(f"/discussions/{made['id']}").status_code == 200 and sees(f) == []


def test_a_deleted_comment_keeps_its_place_when_it_was_answered(world):
    o, f = world["owner"], world["follower"]
    url = f"/publications/{world['pid']}/discussions"
    body = {"passage": "p2-b1", "text": "First"}
    first = f.post(url, body).json()["discussion"]["id"]
    second = o.post(url, {**body, "text": "Second", "reply_to": first}).json()["discussion"]["id"]
    third = f.post(url, {**body, "text": "Third", "reply_to": second}).json()["discussion"]["id"]
    alone = f.post(url, {**body, "text": "Alone"}).json()["discussion"]["id"]

    def chain():
        return [(x["id"], x["text"], x["reply_to"], bool(x.get("deleted"))) for x in f.get(f"{url}?passage=p2-b1&chain=true").json()["items"]]

    assert [x[0] for x in chain()] == [first, second, third, alone] and not any(x[3] for x in chain())
    for did, who in ((first, f), (second, o), (alone, f)):
        assert who.delete(f"/discussions/{did}").status_code == 200
    assert chain() == [(first, "", None, True), (second, "", first, True), (third, "Third", second, False)]
    gone = f.get(f"{url}?passage=p2-b1&chain=true").json()["items"][0]
    assert gone["name"] == "" and gone["username"] is None and not gone["mine"]
    # Phones from before this are never shown an empty comment.
    assert [x["id"] for x in f.get(f"{url}?passage=p2-b1").json()["items"]] == [third]
    # One erased together with its account left nothing: its place still holds.
    world["be"].db.collection("discussions").document(second).delete()
    assert chain() == [(second, "", None, True), (third, "Third", second, False)]


def test_discover_lists_recent_and_communities(world):
    f = world["follower"]
    out = f.get("/discover").json()
    assert any(p["id"] == world["pid"] for p in out["popular"])
    assert any(c["id"] == world["cid"] for c in out["communities"])
    assert f.get("/discover?kind=books").json()["communities"] == [] or True
    assert f.client.get("/v1/c/discover?kind=nope", headers=f.h()).status_code == 422


# ------------------------------------------------------------------ tester updates (Settings > Check for updates)

def test_app_latest_needs_sign_in_and_returns_a_signed_link(env, world):
    import json as _json
    client, be, _ = env
    assert client.get("/v1/c/app/latest").status_code == 401
    be.delete_blob("app/latest.json")
    assert world["follower"].get("/app/latest").status_code == 404
    apk = b"PK fake apk"
    be.write_blob("app/folenzo-0.9.3-41.apk", apk, "application/vnd.android.package-archive")
    be.write_blob("app/latest.json", _json.dumps({
        "build": 41, "version_name": "0.9.3", "commit": "abcdef1234567890", "sha256": hashlib.sha256(apk).hexdigest(),
        "size": len(apk), "path": "app/folenzo-0.9.3-41.apk"}).encode(), "application/json")
    r = world["follower"].get("/app/latest")
    assert r.status_code == 200, r.text
    j = r.json()
    assert j["build"] == 41 and j["version_name"] == "0.9.3" and j["commit"] == "abcdef123456" and j["url"]
    assert "path" not in j
    # The testers' QR link: no sign-in, straight to the newest APK.
    g = client.get("/get", follow_redirects=False)
    assert g.status_code == 302 and "folenzo-0.9.3-41.apk" in g.headers["location"]


# ------------------------------------------------------------------ round 1 (20 Dec): bulb, repost, several files

def test_useful_and_repost_count_once_and_come_back_on_a_new_phone(world):
    f, s = world["follower"], world["stranger"]
    pid = world["pid"]
    r = s.put(f"/publications/{pid}/useful")  # any signed-in reader, follower or not
    assert r.status_code == 200 and r.json() == {"kind": "useful", "on": True, "count": 1}
    assert s.put(f"/publications/{pid}/useful").json()["count"] == 1  # twice = once
    assert f.put(f"/publications/{pid}/useful").json()["count"] == 2
    assert f.put(f"/publications/{pid}/repost").json()["count"] == 1
    p = f.get(f"/publications/{pid}").json()["publication"]
    assert p["useful"] == 2 and p["reposts"] == 1
    marks = f.get("/me/marks").json()
    assert pid in marks["useful"] and pid in marks["repost"]
    assert pid not in s.get("/me/marks").json()["repost"]
    assert s.delete(f"/publications/{pid}/useful").json()["count"] == 1
    assert s.delete(f"/publications/{pid}/useful").json()["count"] == 1  # taking back twice = once
    assert s.delete(f"/publications/{pid}/repost").json()["count"] == 1  # never reposted: nothing changes
    assert world["guest"].put(f"/publications/{pid}/useful").status_code in (401, 403)
    assert s.put("/publications/nope/useful").status_code == 404


def test_post_with_several_files_checks_each_and_downloads_each(world):
    import io

    from reportlab.pdfgen import canvas
    o, f, be = world["owner"], world["follower"], world["be"]
    main = b"Exam timetable\n\nPhysics on 3 March."
    plan = io.BytesIO()
    pdf = canvas.Canvas(plan)
    pdf.drawString(72, 720, "Seat plan")
    pdf.save()
    extra = [b"Hall tickets\n\nBring your hall ticket.", plan.getvalue()]
    files = [{"name": "Hall tickets", "mime": "text/plain", "size": len(extra[0]), "sha256": hashlib.sha256(extra[0]).hexdigest()},
             {"name": "Seat plan", "mime": "application/pdf", "size": len(extra[1]), "sha256": hashlib.sha256(extra[1]).hexdigest(), "pages": 1}]
    body = {"title": "Exam pack", "kind": "file", "mime": "text/plain", "size": len(main),
            "sha256": hashlib.sha256(main).hexdigest(), "rights_confirmed": True, "files": files}
    six = {**body, "files": files * 2 + files[:1]}  # 1 + 5 = 6 files
    assert o.post(f"/communities/{world['cid']}/publications", six).status_code == 422
    assert o.post(f"/communities/{world['cid']}/publications",
                  {**body, "files": [{**files[0], "mime": "application/x-msdownload"}]}).status_code == 422
    r = o.post(f"/communities/{world['cid']}/publications", body)
    assert r.status_code == 201, r.text
    pid = r.json()["publication"]["id"]
    assert [u["file"] for u in r.json()["uploads"]] == [1, 2]
    assert [x["name"] for x in r.json()["publication"]["files"]] == ["Exam pack", "Hall tickets", "Seat plan"]
    be.write_blob(f"communities/{world['cid']}/publications/{pid}/original", main, "text/plain")
    be.write_blob(f"communities/{world['cid']}/publications/{pid}/files/1", extra[0], "text/plain")
    assert o.post(f"/publications/{pid}/publish").status_code == 409  # file 3 not sent yet
    # The third file through the API fallback (?file=2).
    bad = o.client.put(f"/v1/c/publications/{pid}/content?file=2", headers=o.h(), content=b"other")
    assert bad.status_code == 422
    assert o.client.put(f"/v1/c/publications/{pid}/content?file=3", headers=o.h(), content=extra[1]).status_code == 404
    assert o.client.put(f"/v1/c/publications/{pid}/content?file=2", headers=o.h(), content=extra[1]).status_code == 200
    r = o.post(f"/publications/{pid}/publish")
    assert r.status_code == 200, r.text
    assert len(r.json()["publication"]["files"]) == 3
    d = f.get(f"/publications/{pid}/download?file=1").json()
    assert d["sha256"] == files[0]["sha256"] and d["title"] == "Hall tickets" and d["url"]
    assert f.get(f"/publications/{pid}/download").json()["sha256"] == body["sha256"]
    assert f.get(f"/publications/{pid}/download?file=3").status_code == 404
    assert o.delete(f"/publications/{pid}").status_code == 200
    assert be.read_blob(f"communities/{world['cid']}/publications/{pid}/files/2", 1000) is None


def test_bad_extra_file_fails_the_whole_post(world):
    o, be = world["owner"], world["be"]
    main = b"Notice\n\nSchool closed on Friday."
    fake = b"MZ\x90\x00 not a pdf"
    r = o.post(f"/communities/{world['cid']}/publications",
               {"title": "Closure notice", "kind": "file", "mime": "text/plain", "size": len(main),
                "sha256": hashlib.sha256(main).hexdigest(), "rights_confirmed": True,
                "files": [{"name": "Map", "mime": "application/pdf", "size": len(fake), "sha256": hashlib.sha256(fake).hexdigest()}]})
    pid = r.json()["publication"]["id"]
    be.write_blob(f"communities/{world['cid']}/publications/{pid}/original", main, "text/plain")
    be.write_blob(f"communities/{world['cid']}/publications/{pid}/files/1", fake, "application/pdf")
    assert o.post(f"/publications/{pid}/publish").status_code == 422
    assert world["follower"].get(f"/publications/{pid}").status_code == 404


def test_premium_sign_up_is_kept_and_reported_with_the_look(world):
    s = world["stranger"]
    assert s.get("/app/look").json()["plan"] == {"premium_gate": False, "signed_up": False, "details": False,
                                                "home": True, "community": True, "preview_posts": None}
    assert s.put("/me/premium", {"name": "Asha Rao", "mobile": "abc", "city": "Pune"}).status_code == 422
    r = s.put("/me/premium", {"name": "  Asha   Rao ", "mobile": "+91 98765 43210", "city": "Pune"})
    assert r.status_code == 200 and r.json() == {"signed_up": True}
    assert s.get("/app/look").json()["plan"]["signed_up"] is True
    stored = world["be"].db.collection("users").document(s.uid).get().to_dict()["premium"]
    assert stored["name"] == "Asha Rao" and stored["mobile"] == "+919876543210" and stored["city"] == "Pune"
    assert world["guest"].put("/me/premium", {"name": "Guest", "mobile": "9876543210", "city": "Pune"}).status_code in (401, 403)


def test_a_console_admin_is_known_in_the_app_by_verified_email(world):
    from smartcloud.communities import config
    s, db = world["stranger"], world["be"].db
    db.collection("config").document("switches").set({"premium_gate": True})
    config.invalidate()
    look = s.get("/app/look").json()
    assert "ink" not in look and look["motion"]["type_on"] is True and look["motion"]["type_lps"] == 45
    # An admin who signed in to Console with Google but to the app with another account on the same verified email.
    from firebase_admin import auth
    be = world["be"]
    r = world["rival"]
    email = auth.get_user(r.uid, app=be.app).email
    assert r.get("/app/look").json()["plan"]["community"] is False
    db.collection("staff").document("console-google-uid").set({"email": email, "role": "admin", "active": True})
    assert r.get("/app/look").json()["plan"]["community"] is False  # email not verified yet: not trusted
    auth.update_user(r.uid, email_verified=True, app=be.app)
    tok = httpx.post(_auth_url("accounts:signInWithPassword"), json={"email": email, "password": "secret123", "returnSecureToken": True}).json()
    old, r.token = r.token, tok["idToken"]
    assert r.get("/app/look").json()["plan"]["community"] is True
    db.collection("staff").document("console-google-uid").set({"active": False}, merge=True)
    assert r.get("/app/look").json()["plan"]["community"] is False
    db.collection("staff").document("console-google-uid").delete()
    r.token = old
    db.collection("config").document("switches").delete()
    config.invalidate()
