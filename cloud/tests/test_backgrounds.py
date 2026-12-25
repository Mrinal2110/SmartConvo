"""Uploaded backgrounds: only admins, only safe files, the same for everybody, and the way back always there."""

import hashlib
import io
import struct
import subprocess
import shutil

import pytest
from PIL import Image

from smartcloud.communities import backs, config
from test_admin import Person, _make_staff, env, pytestmark, w  # noqa: F401


def picture(form="PNG", size=(1080, 2400), color="white", **more) -> bytes:
    b = io.BytesIO()
    Image.new("RGB", size, color).save(b, form, **more)
    return b.getvalue()


def box(kind: bytes, *inside: bytes) -> bytes:
    body = b"".join(inside)
    return struct.pack(">I4s", len(body) + 8, kind) + body


def video(wide=1080, high=2400, codec=b"avc1", seconds=6, fps=30, profile=100, turn=(0x10000, 0, 0, 0, 0x10000, 0, 0, 0, 0x40000000), tracks=1) -> bytes:
    """The parts of an MP4 that are checked."""
    entry = box(codec, bytes(24), struct.pack(">HH", wide, high), bytes(50), box(b"avcC", bytes([1, profile, 0, 40])))
    stbl = box(b"stbl", box(b"stsd", bytes(4), struct.pack(">I", 1), entry), box(b"stsz", bytes(8), struct.pack(">I", seconds * fps)))
    mdia = box(b"mdia", box(b"mdhd", bytes(12), struct.pack(">II", 1000, seconds * 1000), bytes(4)), box(b"hdlr", bytes(8), b"vide", bytes(12)), box(b"minf", stbl))
    trak = box(b"trak", box(b"tkhd", bytes(40), struct.pack(">9i", *turn), bytes(8)), mdia)
    return box(b"ftyp", b"isom", bytes(4)) + box(b"moov", *[trak] * tracks) + box(b"mdat", bytes(64))


def send(w, p, bid, theme, data):  # noqa: F811
    return w["api"].put(f"/v1/admin/backgrounds/{bid}/{theme}", content=data, headers=p.h())


def upload(w, name="Waves", light=None, dark=None) -> str:  # noqa: F811
    bid = w["boss"].post("/backgrounds", {"name": name}).json()["id"]
    r = send(w, w["boss"], bid, "light", light or picture())
    assert r.status_code == 200 and not r.json()["ready"], r.text
    r = send(w, w["boss"], bid, "dark", dark or picture(color="black"))
    assert r.status_code == 200 and r.json()["ready"], r.text
    return bid


@pytest.fixture
def originals(w):  # noqa: F811
    yield config.DEFAULTS["backgrounds"]
    w["be"].db.collection("config").document("backgrounds").delete()
    config.invalidate()


def test_only_an_admin_can_upload_list_or_publish(w, originals):  # noqa: F811
    bid = w["boss"].post("/backgrounds", {"name": "Draft"}).json()["id"]
    pen = Person(w["api"], w["app"], "pen-backs")
    _make_staff(w["be"], pen, "writer")
    for p in (w["user"], w["owner"], w["mod"], pen):
        assert p.get("/backgrounds").status_code == 403
        assert p.post("/backgrounds", {"name": "Mine"}).status_code == 403
        assert send(w, p, bid, "light", picture()).status_code == 403
        assert p.put("/settings", {"backgrounds": {**originals, "globe_on": False}}).status_code == 403
    assert w["api"].put(f"/v1/admin/backgrounds/{bid}/light", content=picture()).status_code == 401
    assert "light" not in w["be"].db.collection("backgrounds").document(bid).get().to_dict()
    # The app's own server has no way to change one, whoever asks.
    for method in ("PUT", "POST", "DELETE"):
        for path in ("/app/look", f"/app/backgrounds/{bid}/light", "/app/backgrounds"):
            assert w["boss"].c(method, path, {}).status_code in (404, 405)
    assert w["app"].get(f"/v1/c/app/backgrounds/{bid}/light").status_code == 401


def test_phones_get_only_what_is_published(w, originals):  # noqa: F811
    first, second = upload(w, "One"), upload(w, "Two", video(), video())
    ask = lambda b: w["user"].c("GET", f"/app/backgrounds/{b}/dark")  # noqa: E731
    assert w["user"].c("GET", "/app/look").json()["pictures"] == {}
    assert ask(first).status_code == 404 and ask("0" * 20).status_code == 404
    on = {**originals, "space_on": True, "space_pic": first, "globe_pic": second}
    assert w["boss"].put("/settings", {"backgrounds": on}).status_code == 200
    look = w["user"].c("GET", "/app/look").json()
    assert look["backgrounds"] == on and set(look["pictures"]) == {first, second}
    assert look["pictures"][second]["kind"] == "moving" and set(look["pictures"][first]) == {"kind", "light", "dark"}
    got = ask(first).json()
    kept = w["be"].db.collection("backgrounds").document(first).get().to_dict()["dark"]
    assert got["sha256"] == look["pictures"][first]["dark"]["sha256"] == hashlib.sha256(w["be"].read_blob(kept["path"], 9_000_000)).hexdigest()
    # Hidden: phones don't get it any more, and it is still there to go back to.
    assert w["boss"].put("/settings", {"backgrounds": {**on, "space_on": False}}).status_code == 200
    assert ask(first).status_code == 404 and set(w["user"].c("GET", "/app/look").json()["pictures"]) == {second}
    assert w["boss"].put("/settings", {"backgrounds": originals}).status_code == 200
    assert {first, second} <= {x["id"] for x in w["boss"].get("/backgrounds").json()["items"]}


def test_a_finished_one_never_changes_and_a_half_one_is_never_used(w, originals):  # noqa: F811
    bid = upload(w)
    assert send(w, w["boss"], bid, "light", picture()).status_code == 409
    half = w["boss"].post("/backgrounds", {"name": "Half"}).json()["id"]
    send(w, w["boss"], half, "light", picture())
    assert send(w, w["boss"], half, "dark", video()).status_code == 422  # one of each kind
    for pic in (half, "a" * 20):
        assert w["boss"].put("/settings", {"backgrounds": {**originals, "you_pic": pic}}).status_code == 422
    assert w["boss"].put("/settings", {"backgrounds": {**originals, "space_on": True}}).status_code == 422
    assert w["boss"].put("/settings", {"backgrounds": {**originals, "you_fade": 41}}).status_code == 422
    assert half not in {x["id"] for x in w["boss"].get("/backgrounds").json()["items"]}


def test_only_plain_pictures_and_videos_are_taken():
    html = b"<!doctype html><script>alert(1)</script>"
    svg = b"<svg xmlns='http://www.w3.org/2000/svg' width='1080' height='2400'/>"
    moving = io.BytesIO()
    Image.new("RGB", (720, 1600)).save(moving, "WEBP", save_all=True, append_images=[Image.new("RGB", (720, 1600), "red")])
    for bad in (b"", html, svg, picture("GIF"), picture(size=(2400, 1080)), picture(size=(300, 700)), moving.getvalue(), picture()[:900], picture() + bytes(backs.MAX_STILL)):
        with pytest.raises(backs.Refused):
            backs.checked(bad)
    for bad in (video(codec=b"hvc1"), video(2400, 1080), video(2160, 4800), video(seconds=60), video(fps=60), video(profile=110), video(tracks=2), video(tracks=0),
                video(turn=(0, 0x10000, 0, -0x10000, 0, 0, 0, 0, 0x40000000)), video() + bytes(backs.MAX_MOVING), video()[:200], b"\0\0\0\x18ftypisom"):
        with pytest.raises(backs.Refused):
            backs.checked(bad)
    assert backs.checked(video())["wide"] == 1080


def test_a_picture_keeps_only_its_pixels():
    exif = Image.Exif()
    exif[0x010E] = "SECRET PLACE"
    x = backs.checked(picture("JPEG", (2880, 6400), exif=exif.tobytes()) + b"<script>")
    assert (x["wide"], x["high"], x["mime"]) == (1440, 3200, "image/webp") and b"SECRET" not in x["data"] and b"<script>" not in x["data"]


@pytest.mark.skipif(not shutil.which("ffmpeg"), reason="makes a real video")
def test_a_real_video_is_taken(tmp_path):
    def make(*how):
        out = tmp_path / "x.mp4"
        subprocess.run(["ffmpeg", "-y", "-v", "error", "-f", "lavfi", "-i", "testsrc=s=720x1600:r=30:d=2", *how, str(out)], check=True)
        return out.read_bytes()
    plain = ("-c:v", "libx264", "-pix_fmt", "yuv420p")
    assert backs.checked(make(*plain))["high"] == 1600 and backs.checked(make(*plain, "-movflags", "+faststart"))["wide"] == 720
    with pytest.raises(backs.Refused):
        backs.checked(make("-c:v", "mpeg4"))
