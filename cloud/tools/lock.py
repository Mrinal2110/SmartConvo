"""Turns the lock on or off without the console, for a release: Home then needs a person's details, and Community needs an
admin's yes (config/switches "premium_gate"). It is the same setting as Console > Switches > Lock and is written to the
same record of changes. Prints on or off only.

    python -m tools.lock status | on | off
"""

import sys


def main(argv: list[str]) -> int:
    from smartcloud.communities import audit, backend, config
    want = argv[1] if len(argv) == 2 else ""
    if want not in ("status", "on", "off"):
        print("say status, on or off")
        return 2
    backend.set_backend(backend.Backend(pusher=type("P", (), {"send_topic": lambda *a: None, "send_tokens": lambda *a: []})()))
    db = backend.get().db
    config.invalidate()
    before = config.get("switches", db)
    if want != "status" and before["premium_gate"] != (want == "on"):
        after = config.validate("switches", {**before, "premium_gate": want == "on"})
        db.collection("config").document("switches").set(after)
        audit.write(db, "release", "admin", "settings.update", "config", "switches", "Release", before=before, after=after, via="release")
        config.invalidate()
    print("lock is", "on" if config.get("switches", db)["premium_gate"] else "off")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
