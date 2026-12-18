"""Settings staff can change from DoRe Console without a deploy: moderation thresholds, pause switches and the
Home deck's feel.

Stored in Firestore config/moderation, config/switches and config/deck, written only by the admin API. Every instance
reads them at most once a minute; a missing document or field means the default below, so a fresh
project behaves exactly as the constants in api.py used to.
"""

import re
import threading
import time

TTL_SECONDS = 60

DEFAULTS = {
    "moderation": {
        "auto_hide_reports": 5,      # distinct reporters before an item is hidden for review
        "new_account_days": 30,      # accounts younger than this get the lower daily limits
        "strict_after_strikes": 2,   # upheld reports before an account gets the lower limits again
        "limits_new": {"community": 1, "publication": 5, "note": 10, "report": 10},
        "limits_old": {"community": 3, "publication": 30, "note": 30, "report": 30},
    },
    "switches": {
        "usage_paused": False,       # analytics intake: accept and drop
        "publishing_paused": False,  # no new communities or publications
    },
    # Home deck feel (Bru: all design knobs admin-only, users get one fixed screen). The app reads these at
    # start through GET /v1/c/app/look; the defaults are what the app was built with.
    "deck": {
        "shrink_pct": 8,        # how much the top card shrinks as it scrolls away (percent)
        "fade_pct": 85,         # how much it fades as it scrolls away (percent)
        "lag_pct": 100,         # how much the leaving card stays behind: 100 = pinned at the top while the next slides over it (Bru: one over another)
        "snap": False,          # a fling settles on one card at a time (Bru 18 Dec: off, it felt like auto-moving)
        "snap_ms": 0,           # 0 = the phone's own fling; else how long a settle takes (ms)
        "page_size": 20,        # posts loaded per page
        "corner_dp": 22,        # card corner radius
        "gap_dp": 14,           # space between cards
        "pages": 5,             # pages loaded when Home opens (pages x page_size posts)
        "desc_lines": 6,        # description lines shown on a card before "..."
        "hide_head": True,      # the top bar hides while scrolling forward, returns on the way back
        "pull_refresh": True,   # pull down at the top to reload
        "double_tap_source": True,  # double tap a card opens the community that posted it
        "show_sources": True,   # the row of "who posted" chips under the top bar
        "show_types": True,     # the row of file-type chips (PDF, Word...)
        "show_reason": True,    # "@handle . Following / Mentions #word" line on each card
        "mark_keywords": True,  # the reader's keywords are marked in card text
        "show_bookmark": True,  # card buttons
        "show_loved": True,
        "show_ask": True,
        "show_end": True,       # "You're all caught up" text after the last card
        # The 3D deck from the HTML prototype (Bru: "one over other", the 3D effect, keywords at the sides).
        "style": "deck",        # deck = 3D stack (front card on top, the rest tilted behind it); list = plain scrolling list
        "behind": 4,            # cards visible behind the front one
        "tilt10": 32,           # back-card tilt per card, tenths of a degree (Tilt 32, Flat 0, Steep 70)
        "max_tilt": 16,         # most a back card tilts (degrees)
        "away_tilt10": 55,      # tilt of a card flying away off the top, tenths of a degree per card
        "away_dp": 280,         # how far a leaving card travels up per card
        "depth": 90,            # how far back each card sits (bigger = smaller and further away)
        "back_shrink10": 35,    # back-card shrink per card, tenths of a percent
        "dim_pct": 50,          # how dark the furthest back card gets (dark mode; light mode a third of it)
        "speed_pct": 100,       # finger speed: 100 = one card per ~170 dp of drag
        "fling_pct": 100,       # how far a flick carries
        "keyword_chips": True,  # the reader's keywords float at both sides; the front card's ones light up
        "follow_pct": 20,       # how closely the back cards follow the front one: 100 = at once, 20 = calm trailing (prototype Calm)
        "tap_focus": True,      # tap = focus the card (it comes forward; scroll releases it); off = tap opens the post
        "show_counts": True,    # bookmark and loved counts on the card buttons
        "show_hud": True,       # "03/25" position counter next to the file-type chips
        "show_char_count": True,  # "120/300" characters used, bottom right of each card
        # Card colours (prototype: white community card, near-black person card), the same in light and dark mode.
        "light_bg_hex": "#FFFFFF", "light_text_hex": "#0A0A0A", "light_muted_hex": "#6B7280", "light_accent_hex": "#005EA8",
        "dark_bg_hex": "#161616", "dark_text_hex": "#FAFAFA", "dark_muted_hex": "#9CA3AF", "dark_accent_hex": "#78CAFF",
        # Fine sizes and motion (Bru: every scroll customisation in the Console).
        "front_height_pct": 60,    # most of the space the front card may take (percent)
        "strip_dp": 22,    # least of each back card that shows below the front
        "side_dp": 22,    # space at the left and right of the cards
        "top_gap_dp": 12,    # space between the top bar and the front card
        "card_pad_dp": 18,    # padding inside a card
        "title_sp": 21,    # title text size
        "body_sp": 15,    # description text size
        "away_fade_pct": 110,    # how fast a leaving card fades
        "away_grow10": 40,    # how much a leaving card grows, tenths of a percent per card
        "chip_sp": 9,    # keyword chip text size
        "chip_blur10": 18,    # blur on keyword chips that aren't lit, tenths of a dp
        "chip_opacity": 65,    # how visible keyword chips that aren't lit are (percent)
        "chip_lit_scale": 108,    # how much a lit chip grows (percent)
        "pull_dp": 60,    # how far to pull down before it refreshes
        "preload": 4,    # cards before the end when the next page loads
        "show_source": True,     # card: who posted it (community name), top left
        "show_date": True,       # card: "2h" / "3d" top right
        "show_verified": True,   # card: the tick after a verified community's name
        "show_pinned": True,     # card: the "Pinned" label
        "show_file": True,       # card: the file box (type tag, file name, size)
        "show_file_size": True,  # card: the file's size in the file box
        "show_type_tag": True,   # card: the coloured PDF / DOCX tag in the file box
        "card_min_dp": 0,        # card: least height (dp); 0 = as tall as its content
        "zoom_pct": 100,  # the whole deck's size, front card included (percent)
        "camera": 14,     # 3D strength: how far the eye is from the cards; lower = stronger 3D
        "lean": "back",   # the cards behind lean back (top away) or forward (top toward you)
        "dark_for": "people",   # which posts get the dark card: people (a person's own posts; none yet), verified, unverified, all, none
    },
}

# Allowed ranges, checked by the admin API before anything is written.
BOUNDS = {
    "auto_hide_reports": (2, 100),
    "new_account_days": (0, 365),
    "strict_after_strikes": (1, 50),
    "limit": (0, 1000),
    "shrink_pct": (0, 30),
    "fade_pct": (0, 100),
    "lag_pct": (0, 100),
    "snap_ms": (0, 1200),
    "page_size": (5, 50),
    "corner_dp": (0, 40),
    "gap_dp": (0, 40),
    "pages": (1, 10),
    "desc_lines": (0, 12),
    "behind": (1, 8),
    "tilt10": (0, 150),
    "max_tilt": (0, 40),
    "away_tilt10": (0, 200),
    "away_dp": (100, 500),
    "depth": (0, 300),
    "back_shrink10": (0, 100),
    "dim_pct": (0, 80),
    "speed_pct": (30, 300),
    "fling_pct": (0, 300),
    "follow_pct": (5, 100),
    "front_height_pct": (30, 90),
    "strip_dp": (8, 60),
    "side_dp": (0, 48),
    "top_gap_dp": (0, 48),
    "card_pad_dp": (8, 32),
    "title_sp": (14, 30),
    "body_sp": (11, 20),
    "away_fade_pct": (20, 300),
    "away_grow10": (0, 150),
    "chip_sp": (7, 14),
    "chip_blur10": (0, 60),
    "chip_opacity": (10, 100),
    "chip_lit_scale": (100, 130),
    "pull_dp": (30, 150),
    "preload": (1, 15),
    "zoom_pct": (70, 130),
    "card_min_dp": (0, 600),
    "camera": (4, 40),
}

# Settings that are one word from a fixed list.
CHOICES = {"style": ("deck", "list"), "lean": ("back", "forward"), "dark_for": ("people", "verified", "unverified", "all", "none")}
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
        for key in ("auto_hide_reports", "new_account_days", "strict_after_strikes"):
            lo, hi = BOUNDS[key]
            if not lo <= merged[key] <= hi:
                raise ValueError(f"{key} must be between {lo} and {hi}")
        lo, hi = BOUNDS["limit"]
        for group in ("limits_new", "limits_old"):
            for kind, n in merged[group].items():
                if not lo <= n <= hi:
                    raise ValueError(f"{group}.{kind} must be between {lo} and {hi}")
    if name == "deck":
        for key in ("shrink_pct", "fade_pct", "lag_pct", "snap_ms", "page_size", "corner_dp", "gap_dp", "pages", "desc_lines",
                    "behind", "tilt10", "max_tilt", "away_tilt10", "away_dp", "depth", "back_shrink10", "dim_pct", "speed_pct",
                    "fling_pct", "follow_pct", "front_height_pct", "strip_dp", "side_dp", "top_gap_dp", "card_pad_dp", "title_sp", "body_sp", "away_fade_pct", "away_grow10", "chip_sp", "chip_blur10", "chip_opacity", "chip_lit_scale", "pull_dp", "preload", "zoom_pct", "camera", "card_min_dp"):
            lo, hi = BOUNDS[key]
            if not lo <= merged[key] <= hi:
                raise ValueError(f"{key} must be between {lo} and {hi}")
    return merged
