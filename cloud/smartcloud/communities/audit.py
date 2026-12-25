"""Append-only record of every staff action (admin panel and the in-app moderation endpoint).

Written only by the server; no endpoint edits or deletes an entry. Kept for a year (Firestore TTL on
expire_at). Entries name items and accounts by id, never by content, and never carry an email address.
"""

from datetime import datetime, timedelta, timezone

RETENTION_DAYS = 365
ACTIONS = (
    "moderation.remove", "moderation.restore", "moderation.dismiss", "moderation.verify", "moderation.unverify",
    "publication.preview", "user.reveal_email", "user.reveal_mobile", "user.access", "user.disable", "user.enable", "user.strikes_reset", "user.delete",
    "staff.grant", "staff.revoke", "settings.update", "background.upload", "job.rollup", "job.purge", "job.purge_unfinished",
    "official.community_create", "official.publication_create", "official.publish", "demo.load", "demo.remove", "demo.link", "demo.people",
    "access.apply", "access.undo", "access.group", "access.group_delete", "library.tick_later",
    "review.post", "alarm.attack", "alarm.false",
    "request.removed", "request.refused",
    "moderation.hide", "tick.give", "tick.later", "tick.take",
    "hashtag.pin", "hashtag.unpin", "hashtag.hide", "hashtag.unhide", "hashtag.add", "hashtag.ignore", "hashtag.reopen",
)

# The Record page's four filters.
GROUPS = {
    "app": tuple(a for a in ACTIONS if a.split(".")[0] in ("settings", "background", "hashtag", "job", "demo")),
    "content": tuple(a for a in ACTIONS if a.split(".")[0] in ("moderation", "publication", "official", "library", "review", "alarm", "tick", "request")),
    "people": tuple(a for a in ACTIONS if a.split(".")[0] in ("user", "access")),
    "staff": tuple(a for a in ACTIONS if a.split(".")[0] == "staff"),
}


def write(db, actor_uid: str, role: str, action: str, target_kind: str = "", target_id: str = "",
          reason: str = "", before=None, after=None, extra: dict | None = None, via: str = "console") -> str:
    if action not in ACTIONS:
        raise ValueError(f"unknown audit action {action}")
    now = datetime.now(timezone.utc)
    ref = db.collection("admin_audit").document()
    ref.set({"at": now, "actor_uid": actor_uid, "role": role, "action": action, "target_kind": target_kind,
             "target_id": target_id, "reason": reason[:300], "before": before, "after": after,
             "extra": extra or {}, "via": via, "expire_at": now + timedelta(days=RETENTION_DAYS)})
    return ref.id
