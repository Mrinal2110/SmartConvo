"""Settings > Check for updates: the server only trusts a well-formed app/latest.json written by CI."""

import json
import os

os.environ.setdefault("SC_FIREBASE_PROJECT", "demo-folenzo")

from smartcloud.communities.api import parse_latest  # noqa: E402

SHA = "a" * 64


def _raw(**kw):
    d = {"build": 41, "version_name": "0.9.3", "commit": "abc1234", "sha256": SHA, "size": 10, "path": "app/folenzo-41.apk"}
    d.update(kw)
    return json.dumps(d).encode()


def test_good_file_is_read():
    got = parse_latest(_raw())
    assert got["build"] == 41 and got["path"] == "app/folenzo-41.apk" and got["sha256"] == SHA


def test_bad_files_mean_no_update():
    assert parse_latest(None) is None
    assert parse_latest(b"not json") is None
    assert parse_latest(_raw(build=0)) is None
    assert parse_latest(_raw(build="x")) is None
    assert parse_latest(_raw(path="communities/x/original")) is None   # never sign a link outside app/
    assert parse_latest(_raw(path="app/../communities/x")) is None
    assert parse_latest(_raw(sha256="short")) is None
