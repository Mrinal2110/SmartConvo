"""Give older posts their search keywords and hashtags (posts published before these existed had none), and
count the hashtags they get. Posts that carry a word for a hashtag ("tech") get the hashtag itself ("technology"), and a code pin
or an article gets #CodePin or #Article. Communities made before names were held get theirs held.

The cloud runs it itself in the background (api._ensure_keywords, at most every 6 hours, with its own
access); it can also be run by hand where the cloud's credentials are: python -m smartcloud.communities.reindex
Prints counts only.
"""

import json

from . import backend, hashtags, rules, tagstore

RULES = 3  # one more whenever older posts need another look: the cloud then runs this at once


def _old_pin(p: dict) -> bool:
    """A code pin from the panel made before #technology and #code came by themselves. Newer ones (content_tags) keep what
    their maker chose, also when that maker took these out."""
    return bool(p.get("from_console")) and not p.get("content_tags") and p.get("mime") in hashtags.CODE_MIME


def _main_names(db, ref, hidden: set[str] | frozenset[str]) -> bool:
    """Gives one post its hashtags' main names, and an old code pin its two. The counts move with it."""
    from .api import _fs
    fs = _fs()

    @fs.transactional
    def run(txn) -> bool:
        p = ref.get(transaction=txn).to_dict() or {}
        have = p.get("hashtags") or []
        mine = p.get("my_hashtag")
        now = list(dict.fromkeys(t for h in have for t in ([h, hashtags.main_name(h)] if h == mine else [hashtags.main_name(h)])))
        if p.get("status") != "ready":
            return False
        if _old_pin(p):
            now = list(dict.fromkeys([*now, *(t for t in hashtags.CODE_PIN if t not in hidden)]))
            txn.update(ref, {"content_tags": True})
        now += [t for t in hashtags.kinds_of(p) if t not in now and t not in hidden]
        if now == have:
            return False
        group = db.collection("communities").document(p["community_id"]).get().to_dict() or {}
        new, gone = [t for t in now if t not in have], [t for t in have if t not in now]
        words = [w for w in p.get("keywords") or [] if w not in gone]
        txn.update(ref, {"hashtags": now, "keywords": list(dict.fromkeys(words + now))})
        tagstore.count(db, new, group.get("kind", "other"), +1, batch=txn)
        tagstore.count(db, gone, group.get("kind", "other"), -1, batch=txn)
        return True

    return run(db.transaction())


def _hold_names(db) -> None:
    """The oldest community keeps a name two of them have; the other keeps its own name too, but nobody new can take it."""
    from .api import _name_ref, _now
    rows = [(s.id, s.to_dict() or {}) for s in db.collection("communities").where("status", "in", ["active", "hidden"]).limit(5000).stream()]
    for cid, d in sorted(rows, key=lambda r: str(r[1].get("created_at") or "")):
        if d.get("personal") or not d.get("name"):
            continue
        ref = _name_ref(db, d["name"])
        held = ref.get().to_dict()
        if held:
            holder = db.collection("communities").document(held["community_id"]).get().to_dict() or {}
            if holder.get("status") in ("active", "hidden"):
                continue
        ref.set({"community_id": cid, "created_at": _now()})


def run(limit: int = 5000) -> dict:
    be = backend.get()
    db = be.db
    _hold_names(db)
    done = skipped = renamed = 0
    hidden = tagstore.hidden(db)
    kinds: dict[str, str] = {}
    for s in db.collection("publications").where("status", "==", "ready").limit(limit).stream():
        p = s.to_dict()
        if p.get("keywords") and "hashtags" in p:
            skipped += 1
            if any(hashtags.main_name(t) != t for t in p["hashtags"]) or _old_pin(p) or any(t not in p["hashtags"] and t not in hidden for t in hashtags.kinds_of(p)):
                renamed += _main_names(db, s.reference, hidden)
            continue
        raw = be.read_blob(f"communities/{p['community_id']}/publications/{s.id}/blocks.json", 50 * 1024 * 1024)
        blocks = json.loads(raw) if raw else []
        tags = hashtags.of_post(p, blocks, hidden)
        words = rules.post_keywords(p.get("title", ""), p.get("description", ""), blocks)
        s.reference.update({"keywords": hashtags.search_words(words, tags), "hashtags": tags})
        cid = p["community_id"]
        if cid not in kinds:
            kinds[cid] = (db.collection("communities").document(cid).get().to_dict() or {}).get("kind", "other")
        tagstore.count(db, tags, kinds[cid], +1)
        done += 1
    if done or renamed:
        db.collection("summaries").document("hashtags").delete()  # the numbers are added up again
        tagstore.forget_hidden()
    return {"indexed": done, "already": skipped, "renamed": renamed}


if __name__ == "__main__":
    print(json.dumps(run()))
