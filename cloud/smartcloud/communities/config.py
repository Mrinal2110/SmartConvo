"""Settings staff can change from DoRe Console without a deploy: moderation thresholds, pause switches and the
Home's look.

Stored in Firestore config/moderation, config/switches and config/home, written only by the admin API. Every instance
reads them at most once a minute; a missing document or field means the default below, so a fresh
project behaves exactly as the constants in api.py used to.
"""

import re
import threading
import time

from .legal import PRIVACY, TERMS

TTL_SECONDS = 60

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
        # The lock (22 Dec; it was "Free/Premium" on 20 Dec). Off = everything is open. On = Home opens once the
        # person gave their details, Community for people an admin allowed, and the cloud refuses the rest: access.py.
        "premium_gate": False,
    },
    # Read before signing in, and in Settings (see legal.py).
    "legal": {"privacy": PRIVACY, "terms": TERMS},
    # With the lock on: how many of the newest posts Home shows before the person gives their details (Bru, 22 Dec).
    "access": {"preview_posts": 20},
    # The AI ink button (Master 20 Dec, design "Ink button studio"): bottom left on the dock row, the mirror of the +.
    # Tapping it floods the screen in ink and opens a placeholder screen. Hidden for everyone except DoRe admins and
    # the usernames listed here; the cloud sends these settings only to people allowed to see the button.
    "ink_button": {
        "enabled": True,
        "allow_usernames": [],       # who sees it besides admins, typed in Console (username, no @)
        "style": "ink",              # ink, drops (ink with a few drops) or circle (clean circle)
        "lite_on_low_end": True,     # low-RAM phones always get the clean circle
        "open_ms": 520,
        "close_ms": 340,
        "easing": "0.16,1,0.3,1",    # cubic bezier, the same four numbers as Android PathInterpolator
        "lobes": 6,                  # waves around the ink's edge
        "amp_dp": 16,                # wave height
        "rough_dp": 5,               # edge roughness
        "swirl_x10": 6,              # swirl, in tenths (6 = 0.6)
        "points": 32,                # edge points (curves join them)
        "size_dp": 50,
        "margin_dp": 12,
        "label": "AI",               # up to 4 letters
        "reveal_at": 70,             # percent of the flood before the opened screen's content appears
        "fade_ms": 180,
        "scramble_on": True,         # "Coming soon" on the opened screen decodes from random letters (Master 20 Dec)
        "scramble_ms": 70,           # one letter settles every this many ms
    },
    # Motion outside Home (Master 20 Dec): dore's chat answers, the paper-plane upload drawer and My Space rows.
    # Sent to every app with the Home look; phones with animations turned off skip the motion either way.
    "motion": {
        "type_on": True,             # dore's chat answers type in letter by letter (off = they appear at once)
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
        "hide_head": True,       # the top bar (+ keywords, dore., chat, bell) hides on scroll down
        "hide_after_dp": 60,     # ...once the feed has scrolled this far
        "show_again_dp": 4,      # ...and comes back after this much scroll up
        "keyword_chips": True,   # the reader's keywords at the left and right edges ("LEDs"): the only things that light up
        "edge_dots": False,      # edge keywords as small dots; only lit ones show their word
        "lit_by": "visible",     # visible = every post mostly on screen lights its keywords; top = only the top post
        "led_colours": True,     # each lit post gets its own LED colour (red, green, blue; max 3): its border and its edge
                                 # hashtags light in that colour (Bru 19 Dec). Off = the plain system theme. Admin only.
        "chip_sp": 9,            # edge keyword text size
        "chip_opacity": 42,      # how visible an unlit edge keyword is (percent)
        "chip_lit_scale": 108,   # how much a lit edge keyword grows (percent)
        "side_dp": 32,           # space left and right of the cards (room for the edge keywords)
        "gap_dp": 14,            # space between cards
        "card_pad_dp": 18,       # padding inside a card
        "panel_pad_dp": 12,      # padding inside the file panel (the box with the file, title and details)
        "tile_dp": 46,           # width of the file-type icon in the panel
        "post_box": "lines",     # lines = full-width posts with a thin line between them; boxes = each post in a box (Master 19 Dec)
        "corner_dp": 22,         # card corners (the app's cards)
        "headline_sp": 21,       # a post's headline (22 Dec: its description in short bold type; 23 in the prototype was a little big)
        "title_sp": 17,          # title text size (Nunito, like every title in the app)
        "body_sp": 13,           # description text size
        "desc_lines": 4,         # headline lines before it is cut; the app never cuts it below 4 (0 = the post's name instead)
        "card_min_dp": 0,        # least card height; 0 = as tall as its content (round 1, 20 Dec: was 210, posts are boxless)
        "focus_border": True,    # cards on screen get a stronger border
        "show_source": True,     # card: @handle and its letter
        "show_date": True,       # card: "2h"
        "show_verified": True,   # card: VERIFIED / COMMUNITY badge
        "show_pinned": True,     # card: PINNED badge
        "show_type_tag": True,   # card: the .PDF tile in the file box
        "show_file_size": True,  # card: "notes · 1.2 MB · 14 pages"
        "show_card_keywords": False,  # card: the post's keyword tags (plain, never lit: Bru)
        "show_reason": False,    # card: "Following" / "Mentions #water"
        "mark_keywords": False,  # card: the reader's keywords in bold in the description
        "show_file": False,      # card: download (open the file)
        "show_bookmark": True,   # bookmark icon at the right of the actions (round 1)
        "show_loved": False,     # the old heart; replaced by the bulb and Repost (round 1, 20 Dec)
        "show_useful": True,     # the bulb (Useful) with its count
        "show_repost": True,     # Repost with its count
        "show_ask": False,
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
        "double_tap_source": True,  # double tap a card opens who posted it (one tap opens the file sheet)
    },
}

# Allowed ranges, checked by the admin API before anything is written.
BOUNDS = {
    "auto_hide_reports": (2, 100),
    "new_account_days": (0, 365),
    "strict_after_strikes": (1, 50),
    "limit": (0, 1000),
    "communities_total": (1, 10),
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
    "panel_pad_dp": (6, 28),
    "tile_dp": (32, 80),
    "corner_dp": (0, 40),
    "title_sp": (11, 30),
    "headline_sp": (16, 28),
    "body_sp": (9, 20),
    "desc_lines": (0, 12),
    "card_min_dp": (0, 600),
    "fx_particles": (0, 30),
    "fx_speed": (50, 200),
    "open_ms": (200, 1200),
    "close_ms": (150, 1000),
    "lobes": (2, 12),
    "amp_dp": (0, 40),
    "rough_dp": (0, 14),
    "swirl_x10": (0, 25),
    "points": (16, 64),
    "size_dp": (40, 60),
    "margin_dp": (8, 24),
    "reveal_at": (40, 100),
    "fade_ms": (0, 400),
    "scramble_ms": (30, 200),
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
}

# Settings that are one word from a fixed list.
CHOICES = {"lit_by": ("visible", "top"), "post_box": ("lines", "boxes"), "fx_tint": ("ink", "colour"),
           "style": ("ink", "drops", "circle"),
           "easing": ("0.16,1,0.3,1", "0.05,0.7,0.1,1", "0.2,0,0,1", "0.33,0,0.67,1")}
# Free text settings and their longest length.
FREE_TEXT = {"label": 4, "privacy": 40_000, "terms": 40_000}
_USERNAME = re.compile(r"^[a-z0-9_.]{2,30}$")
MAX_ALLOWED = 200


def usernames(value) -> list[str]:
    """Usernames as Console sends them: lower case, no @, no repeats, only real-looking ones, at most MAX_ALLOWED."""
    out: list[str] = []
    for u in value if isinstance(value, list) else []:
        u = str(u).strip().lstrip("@").lower()
        if _USERNAME.match(u) and u not in out:
            out.append(u)
    return out[:MAX_ALLOWED]
_HEX = re.compile(r"^#[0-9A-Fa-f]{6}$")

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
        elif isinstance(v, list):
            out[k] = usernames(s) if s is not None else list(v)
        elif isinstance(v, str) and k in FREE_TEXT:
            out[k] = s.strip()[:FREE_TEXT[k]] if isinstance(s, str) and s.strip() else v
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
    if name in ("home", "ink_button", "motion", "files", "chat", "access"):
        for key, v in DEFAULTS[name].items():
            if isinstance(v, int) and not isinstance(v, bool):
                lo, hi = BOUNDS[key]
                if not lo <= merged[key] <= hi:
                    raise ValueError(f"{key} must be between {lo} and {hi}")
    return merged
