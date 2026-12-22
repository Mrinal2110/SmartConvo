"""Clearing test accounts (tools/clear_accounts.py): admins keep theirs, everyone else goes, and only what was listed."""
import os

import pytest

from test_communities import Account, env  # noqa: F401 - env is the shared fixture
from test_community_pages import _publish

pytestmark = pytest.mark.skipif(not os.environ.get("FIRESTORE_EMULATOR_HOST"), reason="Firebase emulators not running")


def test_only_the_listed_accounts_go_and_admins_keep_everything(env):  # noqa: F811
    from tools import clear_accounts
    client, be, _ = env
    boss, tester = Account(client, "boss", old=True), Account(client, "tester", old=True)
    w = {"be": be}
    be.db.collection("staff").document(boss.uid).set({"role": "admin", "active": True})
    cids = {}
    for who, name in ((boss, "Kept community"), (tester, "Trial community")):
        r = who.post("/communities", {"name": name, "kind": "other", "role": "Staff", "rights_confirmed": True})
        assert r.status_code == 201, r.text
        cids[who.name] = r.json()["community"]["id"]
        _publish(w, who, cids[who.name], file_name="Notes.txt")
    assert boss.put(f"/communities/{cids['tester']}/follow").status_code == 200
    assert tester.put(f"/communities/{cids['boss']}/follow").status_code == 200

    p = clear_accounts.plan(be)
    assert p["stay"] == {"admins": 1, "communities": 1, "posts": 1, "files": 1}
    assert (p["go"]["accounts"], p["go"]["communities"], p["go"]["posts"]) == (1, 1, 1)
    assert "example.test" not in str(p) and tester.uid not in str(p)
    assert be.db.collection("communities").document(cids["tester"]).get().exists  # listing changes nothing

    late = Account(client, "late", old=True)  # signed up after the list: nothing is deleted
    assert "refused" in clear_accounts.clear(be, p["code"])
    assert be.db.collection("communities").document(cids["tester"]).get().exists

    out = clear_accounts.clear(be, clear_accounts.plan(be)["code"])
    assert out["done"] and out["accounts"] == 2
    left = clear_accounts.plan(be)
    assert left["go"]["accounts"] == left["go"]["communities"] == left["go"]["posts"] == 0
    assert left["stay"] == p["stay"] and left["rows_now"]["follows"] == 0
    assert be.db.collection("communities").document(cids["boss"]).get().to_dict()["followers"] == 0
    assert boss.get("/me/profile").status_code == 200 and late.uid


def test_without_an_admin_it_refuses(env):  # noqa: F811
    from tools import clear_accounts
    _, be, _ = env
    for s in be.db.collection("staff").stream():
        s.reference.delete()
    assert "refused" in clear_accounts.clear(be, clear_accounts.plan(be)["code"])
