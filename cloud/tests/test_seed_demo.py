"""Demo seed (tools/seed_demo.py): made-up communities and posts through the app's own code, tagged, removable."""
import os

import httpx
import pytest

pytestmark = pytest.mark.skipif(not os.environ.get("FIRESTORE_EMULATOR_HOST"), reason="Firebase emulators not running")

PROJECT = "demo-dore"
os.environ.setdefault("SC_FIREBASE_PROJECT", PROJECT)
os.environ.setdefault("SC_COMMUNITY_BUCKET", f"{PROJECT}.appspot.com")


def test_seed_apply_is_repeatable_and_remove_cleans_everything():
    from smartcloud.communities import backend
    from tools import seed_demo
    backend.set_backend(backend.Backend(pusher=type("P", (), {"send_topic": lambda *a: None,
                                                              "send_tokens": lambda *a: []})()))
    be = backend.get()
    host = os.environ["FIRESTORE_EMULATOR_HOST"]
    httpx.delete(f"http://{host}/emulator/v1/projects/{PROJECT}/databases/(default)/documents")
    be.db.collection("communities").document("real").set({"handle": "real_one", "name": "Real", "status": "active"})

    made = seed_demo.apply(be, testers=["tester1"])
    n_pubs = sum(len(c[6]) for c in seed_demo.COMMUNITIES) + len(seed_demo.NOTICES)
    n_com = len(seed_demo.COMMUNITIES) + len(seed_demo.MORE_COMMUNITIES)
    assert made == {"communities": n_com, "publications": n_pubs, "follows": n_com, "skipped": 0, "done": True}
    pubs = [s.to_dict() for s in be.db.collection("publications").stream()]
    assert len(pubs) == n_pubs and all(p["demo"] and p["status"] == "ready" for p in pubs)
    # PDFs went through the real checks and their text was kept for the question check.
    pdf = next(p for p in pubs if p["kind"] == "file")
    blocks = be.read_blob(f"communities/{pdf['community_id']}/publications/" +
                          next(s.id for s in be.db.collection("publications").stream() if s.to_dict()["title"] == pdf["title"]) +
                          "/blocks.json", 10_000_000)
    assert blocks and b"Rs" in blocks or b"am" in blocks
    assert sum(1 for s in be.db.collection("communities").stream() if s.to_dict().get("verified")) == 4

    # Running again creates nothing twice.
    again = seed_demo.apply(be, testers=["tester1"])
    assert again["communities"] == 0 and again["publications"] == 0 and again["skipped"] == n_com

    # Someone saved a demo post: removal takes that too, and leaves real data alone.
    pid = next(s.id for s in be.db.collection("publications").stream())
    be.db.collection("saves").document(f"tester1_{pid}").set({"uid": "tester1", "publication_id": pid})
    gone = seed_demo.remove(be)
    assert gone["communities"] == n_com and gone["publications"] == n_pubs and gone["follows"] == n_com and gone["activity"] == 1
    assert seed_demo.status(be) == {"communities": 0, "publications": 0, "handles": 0, "follows": 0, "users": 0, "people_follows": 0}
    left = [s.id for s in be.db.collection("communities").stream()]
    assert left == ["real"]
    assert not list(be.db.collection("saves").stream())


def test_learning_export_skips_demo_posts(tmp_path):
    from smartcloud.communities import learning
    pubs = [("p1", {"status": "ready", "demo": True, "kind": "text", "title": "Demo", "text": "x", "community_id": "c"})]
    exp = learning.build(pubs, {"p1": [{"question": "what", "reply": "x", "status": "replied"}]},
                         lambda p: None, lambda pid, p: [], tmp_path)
    assert "Demo" not in (tmp_path / "accuracy.tsv").read_text()


def test_crowd_fills_home_and_profile_and_removes_cleanly():
    from smartcloud.communities import backend
    from tools import seed_demo
    be = backend.get()
    host = os.environ["FIRESTORE_EMULATOR_HOST"]
    httpx.delete(f"http://{host}/emulator/v1/projects/{PROJECT}/databases/(default)/documents")
    made = seed_demo.crowd(be, tester="bru")
    assert made["communities"] == 51 and made["publications"] == 250 and made["follows"] == 50 + seed_demo.CROWD_READERS
    from smartcloud.communities.social import my_profile
    from smartcloud.communities.api import Caller
    prof = my_profile(Caller("bru", anonymous=False, moderator=False))
    assert prof["following"] == 50 and prof["followers"] == seed_demo.CROWD_READERS
    p = next(s.to_dict() for s in be.db.collection("publications").limit(1).stream())
    assert p["demo"] and p["keywords"] and "loved" in p["reactions"]
    assert seed_demo.crowd(be, tester="bru")["publications"] == 0  # repeatable
    seed_demo.remove(be)
    assert seed_demo.status(be) == {"communities": 0, "publications": 0, "handles": 0, "follows": 0, "users": 0, "people_follows": 0}


def test_demo_people_follow_the_tester_and_remove_cleanly():
    from smartcloud.communities import backend
    from smartcloud.communities.api import Caller
    from smartcloud.communities.people import my_people
    from tools import seed_demo
    be = backend.get()
    host = os.environ["FIRESTORE_EMULATOR_HOST"]
    httpx.delete(f"http://{host}/emulator/v1/projects/{PROJECT}/databases/(default)/documents")
    seed_demo.crowd(be, tester="bru")
    be.db.collection("users").document("bru").set({"name": "Bru", "username": "bru_test"})
    made = seed_demo.people("bru_test", be)
    assert made["people"] == seed_demo.DEMO_PEOPLE and made["communities_owned"] == seed_demo.DEMO_PEOPLE - 10
    mine = my_people(Caller("bru", anonymous=False, moderator=False))
    assert len(mine["followers"]) == 60 and len(mine["following"]) == 40 and len(mine["friends"]) == 40
    assert seed_demo.people("bru_test", be)["edges"] == 0  # repeatable
    seed_demo.remove(be)
    assert seed_demo.status(be)["users"] == 0 and seed_demo.status(be)["people_follows"] == 0
    d = be.db.collection("users").document("bru").get().to_dict()
    assert d.get("followers_people", 0) == 0 and d.get("following_people", 0) == 0
