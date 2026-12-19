"""Give older posts their search keywords and hashtags (posts published before these existed had none), and
count the hashtags they get.

The cloud runs it itself in the background (api._ensure_keywords, at most every 6 hours, with its own
access); it can also be run by hand where the cloud's credentials are: python -m smartcloud.communities.reindex
Prints counts only.
"""

import json

from . import backend, hashtags, rules, tagstore


def run(limit: int = 5000) -> dict:
    be = backend.get()
    db = be.db
    done = skipped = 0
    hidden = tagstore.hidden(db)
    kinds: dict[str, str] = {}
    for s in db.collection("publications").where("status", "==", "ready").limit(limit).stream():
        p = s.to_dict()
        if p.get("keywords") and "hashtags" in p:
            skipped += 1
            continue
        raw = be.read_blob(f"communities/{p['community_id']}/publications/{s.id}/blocks.json", 50 * 1024 * 1024)
        blocks = json.loads(raw) if raw else []
        tags = hashtags.merge(hashtags.own(p.get("own_hashtags") or [], hidden), hashtags.pick(p.get("title", ""), p.get("description", ""), blocks, hidden=hidden))
        words = rules.post_keywords(p.get("title", ""), p.get("description", ""), blocks)
        s.reference.update({"keywords": list(dict.fromkeys(words + tags)), "hashtags": tags})
        cid = p["community_id"]
        if cid not in kinds:
            kinds[cid] = (db.collection("communities").document(cid).get().to_dict() or {}).get("kind", "other")
        tagstore.count(db, tags, kinds[cid], +1)
        done += 1
    return {"indexed": done, "already": skipped}


if __name__ == "__main__":
    print(json.dumps(run()))
