"""Settings staff can change from admin panel without a deploy: moderation thresholds, pause switches and the
Home's look.

Stored in Firestore config/moderation, config/switches and config/home, written only by the admin API. Every instance
reads them at most once a minute; a missing document or field means the default below, so a fresh
project behaves exactly as the constants in api.py used to.
"""

import re
import threading
import time

from . import brand
from .legal import BLANKS, PRIVACY, TERMS, current

TTL_SECONDS = 60

# The small icons a code pin's description can show (Bru, 24 Dec): the app and the panel draw the same 36 (Lucide, ISC).
POST_ICONS = (
    "file-text", "folder", "sparkles", "zap", "layers", "code", "terminal",
    "bookmark", "star", "heart", "flame", "compass", "globe", "lock",
    "shield", "cpu", "database", "cloud", "upload", "download", "paperclip",
    "link", "image", "video", "music", "mic", "camera", "pen-tool",
    "check-circle", "bell", "clock", "calendar", "map-pin", "search", "lightbulb",
    "rocket",
)

# These only float behind a person's own profile, together with the 36 above. The app: ALL_ICONS in Glyphs.kt.
BACK_ICONS = POST_ICONS + (
    "book-open", "coffee", "smile", "gift", "palette", "leaf", "sun", "moon",
    "umbrella", "key", "flag", "puzzle", "headphones", "pencil", "trophy", "plane",
)

DEFAULTS = {
    "moderation": {
        "auto_hide_reports": 5,      # distinct reporters before an item is hidden for review
        "new_account_days": 30,      # accounts younger than this get the lower daily limits
        "strict_after_strikes": 2,   # upheld reports before an account gets the lower limits again
        "communities_total": 3,      # communities one account can make in all (Bru, 22 Dec: three to start with)
        # Posts: people post as much as they want (Mrinal, 23 Dec), so these are only there to stop a script.
        "limits_new": {"publication": 100, "note": 10, "comment": 20, "report": 10},
        "limits_old": {"publication": 300, "note": 30, "comment": 60, "report": 30},
    },
    "switches": {
        "usage_paused": False,       # analytics intake: accept and drop
        "publishing_paused": False,  # no new communities or publications
        "picture_check": False,      # nude or sexual pictures wait for staff (pictures.py); needs Google Cloud Vision switched on
        # The lock (22 Dec; it was "Free/Premium" on 20 Dec). Off = everything is open. On = Home opens once the
        # person gave their details, Community for people an admin allowed, and the cloud refuses the rest: access.py.
        "premium_gate": False,
    },
    # The name and the logo everywhere, and the ones before them (see brand.py).
    "brand": brand.DEFAULT,
    # Read before signing in, and in Settings (see legal.py).
    "legal": {"privacy": PRIVACY, "terms": TERMS, **{k: "" for k in BLANKS}},
    # With the lock on: how many of the newest posts Home shows before the person gives their details (Bru, 22 Dec).
    "access": {"preview_posts": 20},
    # Motion outside Home (Master 20 Dec): folenzo's chat answers, the paper-plane upload drawer and My Space rows.
    # Sent to every app with the Home look; phones with animations turned off skip the motion either way.
    "motion": {
        "type_on": True,             # folenzo's chat answers type in letter by letter (off = they appear at once)
        "type_lps": 45,              # letters a second
        "type_max_ms": 1800,         # long answers speed up so typing never takes longer than this
        "plane_ms": 900,             # the paper plane's glide from one step to the next
        "plane_close_ms": 900,       # after a successful upload, the drawer closes this long after the plane lands
        "hide_btn_ms": 2000,         # the drawer's Hide button appears this long after an upload starts
        "space_lines": True,         # thin grey lines between My Space rows
        "row_delay_ms": 55,          # My Space rows drop in one after another, only when the app has just opened
        "details_ms": 380,           # a row growing into the file's details
        "delete_hold_ms": 2000,      # how long Delete is held
        "tag_drift_s": 14,           # the found hashtags drifting by while a file uploads
    },
    # What a file's details show (App look > Files, 22 Dec).
    "files": {
        "expand_in_space": True,     # in My Space the row itself grows into the details
        "show_opened": True,         # how many people opened it
        "show_keywords": True,
        "show_top_word": True,       # the word used most (My Space)
        "show_picture_text": True,   # words read inside pictures (My Space)
    },
    # Chat with a file (App look > Chat, 22 Dec).
    "chat": {
        "text_sp": 14,
        "spotlight": True,           # on until the person turns it off
        "source_line": True,         # "Page 2, line 4" under an answer
    },
    # The two pictures behind Community (panel: Backgrounds): the icons behind You and the globe. These values are Bru's
    # originals of 25 Dec, and "Back to your original" in the panel returns to them, so don't change them here.
    "backgrounds": {
        "you_on": True,
        "you_moves": True,       # off = the icons stand still
        "you_count": 160,        # icons on the page; a small phone shows as many as fit
        "you_size": 20,          # dp, each icon between 65 and 135 percent of it
        "you_ink": 22,           # how strong they are, percent
        "you_icons": ",".join(BACK_ICONS),
        "you_beam": True,        # the line that parts them
        "you_speed": 100,        # the line's speed, 100 = as designed
        "you_push": 100,         # how far icons give way, 100 = as designed
        "you_tint": "ink",       # ink = the colour of the page's words; colour = you_hex
        "you_hex": "#F5B83D",
        "globe_on": True,
        "globe_moves": True,
        "globe_size": 41,        # half its width, as a percentage of the screen's
        "globe_dots": 3800,      # over the whole ball; the ones on land are drawn
        "globe_stars": 300,
        "globe_ink": 72,
        "globe_spin": 100,       # 100 = as designed
        "globe_beams": 3,        # the lines that circle it
        "globe_speed": 100,      # their speed, 100 = as designed
        "globe_tint": "ink",
        "globe_hex": "#F5B83D",
        # Uploaded ones (backs.py). A place's _pic is the id of the one it shows; "" = the original drawn by the app.
        # My Space has no original, so it stays plain until one is uploaded. _fade: how strong an upload is, percent.
        "you_pic": "",
        "you_fade": 25,
        "globe_pic": "",
        "globe_fade": 25,
        "space_on": False,
        "space_moves": True,
        "space_pic": "",
        "space_fade": 25,
    },
    # Home (Bru 18 Dec: his "ARCHIVE" monochrome file feed replaces the 3D deck, which is deleted). A plain scroll:
    # the top bar hides after a short scroll down and comes back on a small scroll up; no row under it; the reader's
    # keywords sit at the screen edges and light up for the posts on screen. All admin-only (users get one fixed
    # screen). Colours and fonts are the app's own (Bru: one design for the whole app), so there are no colour
    # settings here. The app reads these through GET /v1/c/app/look.
    "home": {
        "page_size": 20,         # posts per page
        "pages": 3,              # pages loaded when Home opens
        "preload": 4,            # posts before the end when the next page loads ("Loading more" spinner)
        "pull_refresh": True,    # pull down at the top to reload
        "pull_dp": 60,           # how far to pull before it reloads
        "hide_head": True,       # the top bar (+ keywords, folenzo., chat, bell) hides on scroll down
        "hide_after_dp": 60,     # ...once the feed has scrolled this far
        "show_again_dp": 4,      # ...and comes back after this much scroll up
        "keyword_chips": True,   # a post's hashtags at its top right, in turn
        "edge_dots": False,      # edge keywords as small dots; only lit ones show their word
        "lit_by": "visible",     # visible = every post mostly on screen lights its keywords; top = only the top post
        "led_colours": True,     # edge hashtags in blue; off = in the text colour
        "chip_sp": 9,            # edge keyword text size
        "chip_opacity": 42,      # how visible an unlit edge keyword is (percent)
        "chip_lit_scale": 108,   # how much a lit edge keyword grows (percent)
        "side_dp": 32,           # space left and right of the cards (room for the edge keywords)
        "gap_dp": 14,            # space between cards
        "card_pad_dp": 18,       # padding inside a card
        "post_box": "lines",     # lines = full-width posts with a thin line between them; boxes = each post in a box (Master 19 Dec)
        "corner_dp": 22,         # card corners (the app's cards)
        "headline_sp": 23,       # a post's headline (its description in short bold type), as big as the final app design has it
        "desc_lines": 4,         # headline lines before it is cut; the app never cuts it below 4 (0 = the post's name instead)
        "card_min_dp": 0,        # least card height; 0 = as tall as its content (round 1, 20 Dec: was 210, posts are boxless)
        "focus_border": True,    # cards on screen get a stronger border
        "show_source": True,     # card: @handle and its letter
        "show_date": True,       # card: "2h"
        "show_verified": True,   # card: VERIFIED / COMMUNITY badge
        "hashtag_filter": True,  # a tap on a post's hashtag opens its card, which can show only its posts; off = a tap does nothing
        "show_pinned": True,     # card: PINNED badge
        "show_type_tag": True,   # card: the .PDF tile in the file box
        "show_file_size": True,  # card: "notes · 1.2 MB · 14 pages"
        "show_reason": False,    # card: "Following" / "Mentions #water"
        "mark_keywords": False,  # card: the reader's keywords in bold in the description
        "show_bookmark": True,   # bookmark icon at the right of the actions (round 1)
        "show_useful": True,     # the bulb (Useful) with its count
        "show_repost": True,     # Repost with its count
        "show_counts": True,     # numbers next to the bulb and Repost
        # The bulb's rising embers and Repost's ratchet and rings (Master's animations).
        "fx_on": True,           # off = icons change with no animation
        "fx_particles": 14,      # embers that rise from the bulb
        "fx_speed": 100,         # animation speed, percent (200 = twice as fast)
        "fx_tint": "ink",        # ink = the app's text colour (monochrome); colour = fx_hex
        "fx_hex": "#F5B83D",     # ember and ring colour when fx_tint is "colour"
        "file_dots": True,       # dotted line between a post and its files (and between files)
        "show_char_count": False,  # "120/300" characters used
        "show_end": True,        # "You're all caught up" after the last post
        # 0.9.96: small icons inside the descriptions of code pin posts. No other post has them.
        "icons_on": True,
        "icons_every_ms": 1800,  # one icon on the screen changes this often
        "icons_colors": "color", # color, soft or mono (black and grey)
        "icon_set": ",".join(POST_ICONS[:24]),  # which icons, by name; none = plain descriptions
        "name_hold_s": 7,        # own profile: how long the name stays before it types the @username, and back
    },
}

# Allowed ranges, checked by the admin API before anything is written.
BOUNDS = {
    "auto_hide_reports": (2, 100),
    "new_account_days": (0, 365),
    "strict_after_strikes": (1, 50),
    "limit": (0, 1000),
    "communities_total": (1, 100),
    "preview_posts": (10, 30),
    "page_size": (5, 50),
    "pages": (1, 10),
    "preload": (1, 15),
    "pull_dp": (30, 150),
    "hide_after_dp": (0, 300),
    "show_again_dp": (0, 60),
    "chip_sp": (7, 14),
    "chip_opacity": (10, 100),
    "chip_lit_scale": (100, 130),
    "side_dp": (0, 48),
    "gap_dp": (0, 40),
    "card_pad_dp": (6, 32),
    "corner_dp": (0, 40),
    "headline_sp": (16, 28),
    "desc_lines": (0, 12),
    "card_min_dp": (0, 600),
    "fx_particles": (0, 30),
    "fx_speed": (50, 200),
    "icons_every_ms": (600, 10000),
    "name_hold_s": (3, 60),
    "type_lps": (10, 120),
    "type_max_ms": (500, 5000),
    "plane_ms": (300, 3000),
    "plane_close_ms": (0, 3000),
    "hide_btn_ms": (500, 10000),
    "row_delay_ms": (0, 120),
    "details_ms": (150, 700),
    "delete_hold_ms": (1000, 3000),
    "tag_drift_s": (6, 30),
    "text_sp": (12, 18),
    # Backgrounds: so words stay readable and phones stay quick. The app holds to the same ranges (BackLook.kt).
    "you_count": (20, 200),
    "you_size": (12, 32),
    "you_ink": (8, 35),
    "you_speed": (40, 200),
    "you_push": (0, 200),
    "globe_size": (25, 48),
    "globe_dots": (1500, 5000),
    "globe_stars": (0, 500),
    "globe_ink": (30, 85),
    "globe_spin": (0, 300),
    "globe_beams": (0, 6),
    "globe_speed": (40, 200),
    "you_fade": (5, 40),
    "globe_fade": (5, 40),
    "space_fade": (5, 40),
}

# Settings that are one word from a fixed list.
CHOICES = {"lit_by": ("visible", "top"), "post_box": ("lines", "boxes"), "fx_tint": ("ink", "colour"), "icons_colors": ("color", "soft", "mono"),
           "you_tint": ("ink", "colour"), "globe_tint": ("ink", "colour")}
# Settings that are any number of words from a fixed list, joined with commas and kept in that list's order.
LISTS = {"icon_set": POST_ICONS, "you_icons": BACK_ICONS}
# Free text settings and their longest length.
FREE_TEXT = {"privacy": 40_000, "terms": 40_000, **{k: 120 for k in BLANKS}}
_HEX = re.compile(r"^#[0-9A-Fa-f]{6}$")
_PIC = re.compile(r"^([0-9a-f]{20})?$")

_lock = threading.Lock()
_cache: dict[str, tuple[float, dict]] = {}


def _merge(default: dict, stored: dict) -> dict:
    out = {}
    for k, v in default.items():
        s = stored.get(k)
        if isinstance(v, dict):
            out[k] = _merge(v, s if isinstance(s, dict) else {})
        elif isinstance(v, bool):
            out[k] = s if isinstance(s, bool) else v
        elif isinstance(v, int):
            out[k] = s if isinstance(s, int) and not isinstance(s, bool) else v
        elif default is brand.DEFAULT:
            out[k] = s if brand.CHECKS[k](s) else v
        elif isinstance(v, str) and k in FREE_TEXT:
            out[k] = current(s.strip(), v)[:FREE_TEXT[k]] if isinstance(s, str) and s.strip() else v
        elif isinstance(v, str) and k in LISTS:
            picked = {x.strip() for x in s.split(",")} if isinstance(s, str) else None
            out[k] = v if picked is None else ",".join(x for x in LISTS[k] if x in picked)
        elif isinstance(v, str) and k.endswith("_pic"):
            out[k] = s if isinstance(s, str) and _PIC.fullmatch(s) else v
        elif isinstance(v, str):
            ok = isinstance(s, str) and (bool(_HEX.match(s)) if k.endswith("_hex") else s in CHOICES.get(k, (v,)))
            out[k] = s.upper() if ok and k.endswith("_hex") else (s if ok else v)
        else:
            out[k] = v
    return out


def get(name: str, db=None) -> dict:
    """The merged settings document (defaults filled in), cached for TTL_SECONDS."""
    now = time.monotonic()
    with _lock:
        hit = _cache.get(name)
        if hit and now - hit[0] < TTL_SECONDS:
            return hit[1]
    stored = {}
    try:
        if db is None:
            from . import backend
            db = backend.get().db
        snap = db.collection("config").document(name).get()
        stored = (snap.to_dict() or {}) if snap.exists else {}
    except Exception:  # Firestore trouble: fall back to the defaults rather than fail the call
        stored = {}
    value = _merge(DEFAULTS[name], stored)
    with _lock:
        _cache[name] = (now, value)
    return value


def last(name: str) -> dict:
    """What get() last found, without asking the database."""
    with _lock:
        hit = _cache.get(name)
    return hit[1] if hit else DEFAULTS[name]


def invalidate() -> None:
    with _lock:
        _cache.clear()


def validate(name: str, value: dict) -> dict:
    """A complete, checked settings document, or ValueError naming the first bad field."""
    if name not in DEFAULTS:
        raise ValueError("unknown settings")
    merged = _merge(DEFAULTS[name], value)
    if name == "moderation":
        for key in ("auto_hide_reports", "new_account_days", "strict_after_strikes", "communities_total"):
            lo, hi = BOUNDS[key]
            if not lo <= merged[key] <= hi:
                raise ValueError(f"{key} must be between {lo} and {hi}")
        lo, hi = BOUNDS["limit"]
        for group in ("limits_new", "limits_old"):
            for kind, n in merged[group].items():
                if not lo <= n <= hi:
                    raise ValueError(f"{group}.{kind} must be between {lo} and {hi}")
    if name == "backgrounds" and not merged["you_icons"]:
        raise ValueError("choose at least one icon, or switch the icons off")
    if name == "backgrounds" and merged["space_on"] and not merged["space_pic"]:
        raise ValueError("My Space has no background yet, upload one first")
    if name in ("home", "motion", "files", "chat", "access", "backgrounds"):
        for key, v in DEFAULTS[name].items():
            if isinstance(v, int) and not isinstance(v, bool):
                lo, hi = BOUNDS[key]
                if not lo <= merged[key] <= hi:
                    raise ValueError(f"{key} must be between {lo} and {hi}")
    return merged
