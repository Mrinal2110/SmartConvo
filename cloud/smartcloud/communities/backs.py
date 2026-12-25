"""Backgrounds an admin uploads for Profile, Community and My Space (panel: Backgrounds).

Each has a light and a dark file: both a still picture, or both a silent video that loops. Nothing here is ever run: a
picture is drawn anew before it is kept, so only its pixels stay, and a video must be a plain H.264 MP4, which the phone's
own player shows. Pages, scripts, SVG and animated pictures are refused.

backgrounds/{id}: {name, kind: "still" | "moving", ready, light, dark: {path, mime, sha256, size, wide, high}, at, by}.
A ready one never changes and is never deleted, so an admin can always go back to it. The two originals are drawn by the app
itself and aren't here. The app gets only the ones in use, the same for everybody.
"""

import hashlib
import io
import re
import struct

from . import backend, config

THEMES = ("light", "dark")
PLACES = ("you", "globe", "space")   # behind Profile, Community and My Space
MAX_STILL = 5 * 1024 * 1024
MAX_MOVING = 8 * 1024 * 1024
MAX_KEPT = 100
WIDE, HIGH = 1440, 3200              # a still is made this small if it is bigger
ID = re.compile(r"^[0-9a-f]{20}$")

_known: dict[str, dict] = {}         # ready ones never change


class Refused(ValueError):
    """Why a file can't be a background, in words for the admin."""


def checked(data: bytes) -> dict:
    """{kind, mime, data, wide, high} of a file that may be a background, or Refused."""
    if not data:
        raise Refused("this file is empty")
    if data[4:8] == b"ftyp":
        if len(data) > MAX_MOVING:
            raise Refused("a moving background can be 8 MB at most")
        try:
            wide, high = _video(data)
        except (struct.error, IndexError, ZeroDivisionError):
            raise Refused("this video can't be read, export it again as an H.264 MP4")
        return {"kind": "moving", "mime": "video/mp4", "data": data, "wide": wide, "high": high}
    if len(data) > MAX_STILL:
        raise Refused("a still background can be 5 MB at most")
    return {"kind": "still", **_still(data)}


def _upright(wide: int, high: int) -> None:
    if high < wide * 1.5:
        raise Refused(f"this is {wide} x {high}; a background stands upright, like 1440 x 3200")
    if wide < 720:
        raise Refused(f"this is {wide} x {high}; it needs to be at least 720 wide")


def _still(data: bytes) -> dict:
    from PIL import Image
    try:
        with Image.open(io.BytesIO(data), formats=("PNG", "JPEG", "WEBP")) as im:
            if getattr(im, "n_frames", 1) > 1:
                raise Refused("a moving background has to be an MP4")
            _upright(*im.size)
            if im.width * im.height > 40_000_000:
                raise Refused("this picture is too large, make it 1440 x 3200")
            im.load()
            clear = im.mode in ("RGBA", "LA", "PA") or "transparency" in im.info
            out = im.convert("RGBA" if clear else "RGB")
    except Refused:
        raise
    except Exception:
        raise Refused("use a PNG, JPG or WebP picture, or an MP4 video")
    out.thumbnail((WIDE, HIGH), Image.Resampling.LANCZOS)
    kept = io.BytesIO()
    out.save(kept, "WEBP", quality=90)
    return {"mime": "image/webp", "data": kept.getvalue(), "wide": out.width, "high": out.height}


# ---------------------------------------------------------------- videos

def _boxes(b: bytes, at: int, end: int):
    """The boxes of an MP4 between [at] and [end]: (type, start of what is in it, its end)."""
    while at + 8 <= end:
        size, kind = struct.unpack(">I4s", b[at:at + 8])
        head = 8
        if size == 1:
            size, head = struct.unpack(">Q", b[at + 8:at + 16])[0], 16
        elif size == 0:
            size = end - at
        if size < head or at + size > end:
            raise Refused("this video is broken, export it again as an H.264 MP4")
        yield kind, at + head, at + size
        at += size


def _box(b: bytes, span: tuple[int, int], *way: bytes) -> tuple[int, int]:
    for name in way:
        span = next(((s, e) for k, s, e in _boxes(b, *span) if k == name), None)
        if span is None:
            raise Refused("this video can't be read, export it again as an H.264 MP4")
    return span


def _video(b: bytes) -> tuple[int, int]:
    moov = _box(b, (0, len(b)), b"moov")
    pictures = []
    for kind, s, e in _boxes(b, *moov):
        if kind == b"trak":
            what = _box(b, (s, e), b"mdia", b"hdlr")[0]
            if b[what + 8:what + 12] == b"vide":
                pictures.append((s, e))
    if len(pictures) != 1:
        raise Refused("this file needs exactly one video in it")
    track = pictures[0]
    stbl = _box(b, track, b"mdia", b"minf", b"stbl")
    first, _ = _box(b, stbl, b"stsd")
    size, codec = struct.unpack(">I4s", b[first + 8:first + 16])
    if codec not in (b"avc1", b"avc3"):
        raise Refused("save the video as H.264; this one uses another format that many phones can't play")
    wide, high = struct.unpack(">HH", b[first + 40:first + 44])
    avc, _ = _box(b, (first + 94, first + 8 + size), b"avcC")
    if b[avc + 1] not in (66, 77, 88, 100):
        raise Refused("save the video as ordinary 8-bit H.264")
    turned = struct.unpack(">9i", _matrix(b, _box(b, track, b"tkhd")[0]))
    if turned[0] != 0x10000 or turned[4] != 0x10000:
        raise Refused("this video is stored on its side, export it upright")
    _upright(wide, high)
    if wide > 1080 or high > 2400:
        raise Refused(f"this video is {wide} x {high}; it can be 1080 x 2400 at most")
    clock, long = _length(b, _box(b, track, b"mdia", b"mdhd")[0])
    seconds = long / clock
    if not 1 <= seconds <= 20:
        raise Refused(f"this video is {seconds:.1f} seconds long; make it 4 to 15")
    frames = struct.unpack(">I", b[(z := _box(b, stbl, b"stsz")[0]) + 8:z + 12])[0]
    if not frames or frames / seconds > 31:
        raise Refused("this video needs to be 30 frames a second at most")
    return wide, high


def _matrix(b: bytes, tkhd: int) -> bytes:
    at = tkhd + (52 if b[tkhd] == 1 else 40)
    return b[at:at + 36]


def _length(b: bytes, mdhd: int) -> tuple[int, int]:
    return struct.unpack(">IQ", b[mdhd + 20:mdhd + 32]) if b[mdhd] == 1 else struct.unpack(">II", b[mdhd + 12:mdhd + 20])


# ---------------------------------------------------------------- what is kept, and what is in use

def keep(bid: str, theme: str, x: dict) -> dict:
    """Stores a checked file and returns what the database remembers of it."""
    sha = hashlib.sha256(x["data"]).hexdigest()
    path = f"backgrounds/{bid}/{theme}-{sha[:12]}.{'mp4' if x['kind'] == 'moving' else 'webp'}"
    backend.get().write_blob(path, x["data"], x["mime"])
    return {"path": path, "mime": x["mime"], "sha256": sha, "size": len(x["data"]), "wide": x["wide"], "high": x["high"]}


def ready(bid: str) -> dict | None:
    if not ID.match(bid):
        return None
    if bid not in _known:
        d = backend.get().db.collection("backgrounds").document(bid).get().to_dict() or {}
        if not d.get("ready"):
            return None
        _known[bid] = d
    return _known[bid]


def in_use() -> dict[str, dict]:
    look = config.get("backgrounds")
    ids = {look[f"{p}_pic"] for p in PLACES if look[f"{p}_on"] and look[f"{p}_pic"]}
    return {i: d for i in sorted(ids) if (d := ready(i))}


def for_phones() -> dict:
    """What a phone has to know of the uploaded ones in use. It asks for a file only when it doesn't have it yet."""
    return {i: {"kind": d["kind"], **{t: {"sha256": d[t]["sha256"], "size": d[t]["size"]} for t in THEMES}} for i, d in in_use().items()}
