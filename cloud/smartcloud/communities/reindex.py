"""Give older posts their search keywords (posts published before keyword search had none).

The cloud runs it itself in the background (api._ensure_keywords, at most every 6 hours, with its own
access); it can also be run by hand where the cloud's credentials are: python -m smartcloud.communities.reindex
Prints counts only.
"""

import json

from . import backend, rules


def run(limit: int = 5000) -> dict:
    be = backend.get()
    db = be.db
    done = skipped = 0
    for s in db.collection("publications").where("status", "==", "ready").limit(limit).stream():
        p = s.to_dict()
        if p.get("keywords"):
            skipped += 1
            continue
        raw = be.read_blob(f"communities/{p['community_id']}/publications/{s.id}/blocks.json", 50 * 1024 * 1024)
        blocks = json.loads(raw) if raw else []
        s.reference.update({"keywords": rules.post_keywords(p.get("title", ""), p.get("description", ""), blocks)})
        done += 1
    return {"indexed": done, "already": skipped}


if __name__ == "__main__":
    print(json.dumps(run()))
