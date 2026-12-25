"""The picture check: what is posted is looked at for nude or sexual pictures before anybody sees it.

Google Cloud Vision (SafeSearch) gives each picture a likelihood. It is not a generative model, it learns nothing about
who posted, and it can't tell whether somebody agreed to a picture or how old they are: it only finds what a person has
to look at. A flagged post waits for staff, and is taken down by itself after AUTO_HOURS (admin/overdue.py).

Looked at: posted pictures, moving ones at three moments, pages of a PDF, pictures inside Word and PowerPoint files and
inside web pages, covers and profile photos. Not looked at: words, the code itself, and pictures a page fetches from
other sites. At most MOST pictures of one post are sent, spread over all of it. They go as small copies without a name.

blocked_files/{sha256}: files taken down as sexual or harmful to a child. The same file never goes live again by itself.
"""

import base64
import io
import json
import logging
import re
import subprocess
import sys
import zipfile
from datetime import timedelta

if __name__ != "__main__":  # drawing a PDF runs this file alone, without folenzo
    from . import config, pdfread

log = logging.getLogger("smartcloud")
MOST = 16            # pictures of one post; also the most Google takes in one call
SIDE = 640           # the longest side of the copy that is sent
PIXELS = 40_000_000  # a bigger one isn't opened here: it could cost the whole server's memory
AUTO_HOURS = 12      # nobody decided: it is taken down by itself (Mrinal, 25 Dec)
FLAGGED = ("LIKELY", "VERY_LIKELY")
URL = "https://vision.googleapis.com/v1/images:annotate"
INSIDE = re.compile(r"^(?:word|ppt)/media/[^/]+\.(?:jpe?g|png|gif|webp|bmp)$", re.I)
IN_PAGE = re.compile(rb"data:image/(?:jpeg|jpg|png|gif|webp);base64,([A-Za-z0-9+/=\s]{200,})", re.I)
# The kinds a copy is looked for in. A script or a text can be the same in many honest posts.
SEEN = ("application/pdf", "image/", "application/vnd.openxmlformats")


class NotChecked(Exception):
    """The pictures couldn't be looked at."""


def on() -> bool:
    return config.get("switches")["picture_check"]


def spread(items: list, most: int = MOST) -> list:
    """At most [most] of them, evenly over the whole list, with the first and the last."""
    if len(items) <= most:
        return items
    return [items[round(i * (len(items) - 1) / (most - 1))] for i in range(most)]


def _small(data: bytes) -> list[bytes]:
    """One picture as small JPEGs: one, or three moments of a moving one."""
    from PIL import Image
    out = []
    with Image.open(io.BytesIO(data)) as im:
        im.draft("RGB", (SIDE, SIDE))  # a JPEG is opened small, whatever its size
        if im.width * im.height > PIXELS:
            raise NotChecked("too many pixels")
        frames = getattr(im, "n_frames", 1)
        for at in sorted({0, frames // 2, frames - 1}):
            if frames > 1:
                im.seek(at)
            small = im.convert("RGBA")
            small.thumbnail((SIDE, SIDE))
            flat = Image.new("RGB", small.size, "white")
            flat.paste(small, mask=small.getchannel("A"))
            buf = io.BytesIO()
            flat.save(buf, "JPEG", quality=85)
            out.append(buf.getvalue())
    return out


def _pages(data: bytes) -> list[bytes]:
    """Pages of a PDF, drawn in a process of their own, like its text (pdfread.py)."""
    if not pdfread._one.acquire(timeout=pdfread.WALL_SECONDS):
        raise NotChecked("busy reading other files")
    try:
        done = subprocess.run([sys.executable, "-I", __file__, str(MOST), str(SIDE)], input=data, env={},
                              stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, timeout=pdfread.WALL_SECONDS)
    except subprocess.TimeoutExpired:
        raise NotChecked("the PDF took too long")
    finally:
        pdfread._one.release()
    if done.returncode:
        raise NotChecked("the PDF can't be drawn")
    return [base64.b64decode(json.loads(x)) for x in done.stdout.splitlines()]


def of(data: bytes, mime: str) -> list[bytes]:
    """The pictures in one file, small. Raises NotChecked when it has some that can't be opened."""
    try:
        if mime.startswith("image/"):
            return _small(data)
        if mime == "application/pdf":
            return _pages(data)
        if mime.startswith("application/vnd.openxmlformats"):
            with zipfile.ZipFile(io.BytesIO(data)) as z:
                rows = [r for r in z.infolist() if INSIDE.match(r.filename) and r.file_size <= 25 * 1024 * 1024]
                return [x for r in spread(rows) for x in _small(z.read(r))[:1]]
        if mime == "text/html":
            return [x for m in spread(IN_PAGE.findall(data)) for x in _small(base64.b64decode(m))[:1]]
    except NotChecked:
        raise
    except Exception as e:  # noqa: BLE001 - damaged, or a kind Pillow doesn't know
        raise NotChecked(type(e).__name__)
    return []


def _ask(pics: list[bytes]) -> list[dict]:
    """Google's answer for each picture. Tests put their own in its place."""
    import google.auth
    import httpx
    from google.auth.transport.requests import Request
    creds, _ = google.auth.default(scopes=["https://www.googleapis.com/auth/cloud-platform"])
    creds.refresh(Request())
    r = httpx.post(URL, headers={"Authorization": f"Bearer {creds.token}"}, timeout=25, json={"requests": [
        {"image": {"content": base64.b64encode(p).decode()}, "features": [{"type": "SAFE_SEARCH_DETECTION"}]} for p in pics]})
    r.raise_for_status()
    return r.json()["responses"]


def sexual(pics: list[bytes]) -> bool:
    """Whether any of them looks nude or sexual. Raises NotChecked when Google gave no answer."""
    pics = spread(pics)
    if not pics:
        return False
    try:
        said = [a["safeSearchAnnotation"]["adult"] for a in _ask(pics)]
    except Exception as e:  # noqa: BLE001 - network, quota, or the service isn't switched on
        log.warning("pictures not checked: %s", type(e).__name__)
        raise NotChecked(type(e).__name__)
    if len(said) != len(pics) or "UNKNOWN" in said:
        raise NotChecked("no answer for every picture")
    return any(x in FLAGGED for x in said)


def one(data: bytes) -> bool:
    """A single picture on its own page: a cover, a profile photo, a poster."""
    return on() and sexual(of(data, "image/"))


# ---------------------------------------------------------------- the same file again

def marks(p: dict) -> list[str]:
    """The checksums of the files in a post that can show something."""
    files = [p, *(p.get("files") or [])] if p.get("kind") == "file" else []
    return list(dict.fromkeys(f["sha256"] for f in files if f.get("sha256") and (f.get("mime") or "").startswith(SEEN)))


def block(db, p: dict, pid: str) -> None:
    from .api import _now
    for m in marks(p):
        db.collection("blocked_files").document(m).set({"publication_id": pid, "at": _now()})


def unblock(db, p: dict) -> None:
    for m in marks(p):
        db.collection("blocked_files").document(m).delete()


def blocked(db, p: dict) -> bool:
    refs = [db.collection("blocked_files").document(m) for m in marks(p)]
    return any(x.exists for x in db.get_all(refs)) if refs else False


def copies(db, p: dict, pid: str) -> list[str]:
    """Other posts that hold one of the same files. "marks" is kept since 25 Dec; before that only the main file is found."""
    from firebase_admin import firestore
    out = set()
    for m in marks(p):
        for f in (firestore.FieldFilter("marks", "array_contains", m), firestore.FieldFilter("sha256", "==", m)):
            out |= {s.id for s in db.collection("publications").where(filter=f).limit(300).stream()
                    if (s.to_dict() or {}).get("status") in ("ready", "hidden", "waiting", "private")}
    return sorted(out - {pid})


def due(since):
    return since + timedelta(hours=AUTO_HOURS)


def _child(most: int, side: int) -> None:
    import resource
    resource.setrlimit(resource.RLIMIT_CPU, (15, 15))
    resource.setrlimit(resource.RLIMIT_AS, (512 * 1024 * 1024,) * 2)
    resource.setrlimit(resource.RLIMIT_CORE, (0, 0))
    import pypdfium2 as pdfium
    pdf = pdfium.PdfDocument(sys.stdin.buffer.read())
    n = len(pdf)
    for i in range(n) if n <= most else sorted({round(k * (n - 1) / (most - 1)) for k in range(most)}):
        page = pdf[i]
        im = page.render(scale=side / max(page.get_size())).to_pil().convert("RGB")
        buf = io.BytesIO()
        im.save(buf, "JPEG", quality=85)
        sys.stdout.write(json.dumps(base64.b64encode(buf.getvalue()).decode()) + "\n")
        page.close()


if __name__ == "__main__":
    _child(int(sys.argv[1]), int(sys.argv[2]))
