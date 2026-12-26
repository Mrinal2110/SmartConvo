"""Plain rules with no Firebase in them, so they are tested on their own: handles, look-alike names,
search words, file checks and question clean-up."""

import base64
import codecs
import html
import io
import re
import struct
import threading
import unicodedata
import zipfile
from urllib.parse import unquote_plus

from . import pdfread

HANDLE = re.compile(r"^[a-z0-9_]{3,30}$")
RESERVED = {
    "admin", "administrator", "folenzo", "dore", "dory", "docre", "smartconvo", "support", "help", "helpdesk", "official",
    "moderator", "mod", "mods", "root", "system", "api", "www", "team", "security", "verified", "null",
    "undefined", "about", "settings", "me", "feed", "search", "login", "signup", "privacy", "terms",
    "grievance", "legal", "abuse", "report", "staff", "google", "firebase", "android",
}

# Files a post can carry, by the type the phone declares; the value is also the ending a download gets. The bytes are
# checked too (sniff), never only the name.
UNKNOWN = "application/octet-stream"  # a kind folenzo doesn't know: a person at folenzo looks at it before it goes live
MIME = {
    "application/pdf": "pdf",
    "text/plain": "txt",
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document": "docx",
    "application/vnd.openxmlformats-officedocument.presentationml.presentation": "pptx",
    "application/vnd.openxmlformats-officedocument.presentationml.slideshow": "ppsx",
    "image/jpeg": "jpg",
    "image/png": "png",
    "image/webp": "webp",
    "image/gif": "gif",
    "text/html": "html",
    "text/x-python": "py",
    "text/javascript": "js",
    "application/javascript": "js",
    "text/css": "css",
    "application/json": "json",
    "text/markdown": "md",
    UNKNOWN: "other",
}
PICTURES = ("jpg", "png", "webp", "gif")
SLIDES = ("pptx", "ppsx")
CODE = ("py", "js", "css", "json")
WRITING = ("txt", "md", "html", *CODE)  # kinds that are plain text inside
MAX_PIXELS = 250_000_000  # the biggest phone cameras give 200 million; a small file can claim billions and choke a phone
MAX_FILE = 25 * 1024 * 1024
MAX_TEXT_UPDATE = 20_000


def clean_handle(raw: str) -> str:
    return raw.strip().lstrip("@").lower()


def _ours(handle: str) -> bool:
    """Starts with the app's name of today (brand.py): nobody else may look like the app. Earlier names stay shut above."""
    from . import config
    name = re.sub(r"[^a-z0-9]", "", config.last("brand")["name"].lower())
    return len(name) >= 3 and handle.replace("_", "").startswith(name)


def handle_problem(handle: str, official: bool = False) -> str | None:
    """official: dore's own communities, made by staff in the Console, may use the reserved names."""
    if not HANDLE.match(handle):
        return "Handles use 3 to 30 lowercase letters, digits or _."
    if official:
        return None
    if handle in RESERVED or handle.startswith(("folenzo", "dore", "dory", "docre", "smartconvo")) or _ours(handle) or any(
            handle.startswith(r) and len(handle) - len(r) <= 2 for r in ("admin", "official", "support")):
        return "This handle is reserved."
    return None


def handle_from_name(name: str, suffix: str) -> str:
    """A hidden handle for a community made by name only (Bru, 19 Dec: communities show just a name). The name's
    letters and digits joined by _, cut to fit, then "_" and [suffix], so two "Green Valley School"s both work."""
    base = "_".join(re.findall(r"[a-z0-9]+", _fold(name)))[: 30 - len(suffix) - 1].strip("_") or "community"
    if base in RESERVED or _ours(base) or base.startswith(("folenzo", "dore", "dory", "docre", "smartconvo", "admin", "official", "support")):
        base = "c_" + base[:20]
    return f"{base}_{suffix}"


def _skeleton(text: str) -> str:
    """What a name looks like, ignoring case, accents, spaces, _ and look-alike digits (0/o, 1/l, 5/s)."""
    t = unicodedata.normalize("NFKD", text.lower())
    t = "".join(c for c in t if not unicodedata.combining(c))
    t = t.translate(str.maketrans({"0": "o", "1": "l", "3": "e", "4": "a", "5": "s", "7": "t", "8": "b", "@": "a"}))
    return re.sub(r"[^a-z]", "", t)


def _distance(a: str, b: str, cap: int = 3) -> int:
    if abs(len(a) - len(b)) > cap:
        return cap + 1
    prev = list(range(len(b) + 1))
    for i, ca in enumerate(a, 1):
        cur = [i]
        for j, cb in enumerate(b, 1):
            cur.append(min(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + (ca != cb)))
        prev = cur
    return prev[-1]


def imitates(candidate: str, verified: list[str]) -> str | None:
    """The verified name or handle this one imitates, if any. Exact match counts (a second
    @greenvalley_school is not allowed next to a verified @greenvalleyschool)."""
    c = _skeleton(candidate)
    if len(c) < 3:
        return None
    for v in verified:
        s = _skeleton(v)
        if len(s) < 4:
            continue
        if c == s or (len(s) >= 6 and s in c) or _distance(c, s) <= (1 if len(s) < 8 else 2):
            return v
    return None


_WORD = re.compile(r"[a-z0-9]+")


def search_words(*texts: str) -> list[str]:
    """Lowercase words and their 3+ letter prefixes, so "green val" finds "Green Valley School"."""
    out: set[str] = set()
    for t in texts:
        for w in _WORD.findall(_fold(t)):
            for n in range(3, min(len(w), 15) + 1):
                out.add(w[:n])
    return sorted(out)[:200]


def _fold(text: str) -> str:
    t = unicodedata.normalize("NFKD", text.lower())
    return "".join(c for c in t if not unicodedata.combining(c))


# Common English words that never make a useful keyword.
STOP = frozenset("""a about above after again all also am an and any are as at be because been before being below
between both but by can could did do does doing done down during each else even every few for from further get gets
got had has have having he her here hers him his how i if in into is it its itself just like made make many may me
might more most much must my no nor not now of off on once one only or other our ours out over own per please same
she should since so some such than that the their theirs them then there these they this those through to too two
under until up upon us very was we were what when where which while who whom whose why will with within without would
yes yet you your yours page pages section chapter www http https com org pdf""".split())
MAX_KEYWORDS = 150


def post_keywords(title: str, description: str, blocks: list[dict]) -> list[str]:
    """The words a post can be found by in keyword search: every word of the title and description, plus the
    document's most used words (60) and two-word phrases (20, used at least twice, so "street food" works).
    Lowercase and accents folded, like what people type."""
    def words(t: str) -> list[str]:
        return [w for w in _WORD.findall(_fold(t)) if len(w) >= 2 and not w.isdigit()]

    head = words(title + " " + description)
    out: dict[str, None] = {}
    for w in head:
        if w not in STOP:
            out[w] = None
    for a, b in zip(head, head[1:]):
        if a not in STOP and b not in STOP:
            out[f"{a} {b}"] = None
    counts: dict[str, int] = {}
    pairs: dict[str, int] = {}
    for blk in blocks:
        ws = words(str(blk.get("text", "")))
        for w in ws:
            if len(w) >= 3 and w not in STOP:
                counts[w] = counts.get(w, 0) + 1
        for a, b in zip(ws, ws[1:]):
            if a not in STOP and b not in STOP and len(a) >= 3 and len(b) >= 3:
                pairs[f"{a} {b}"] = pairs.get(f"{a} {b}", 0) + 1
    for w, _ in sorted(counts.items(), key=lambda x: (-x[1], x[0]))[:60]:
        out[w] = None
    for w, n in sorted(pairs.items(), key=lambda x: (-x[1], x[0]))[:20]:
        if n >= 2:
            out[w] = None
    return list(out)[:MAX_KEYWORDS]


def keyword_list(raw: str) -> list[str]:
    """The keywords a search asks for ("farming,street food"), folded like post_keywords; at most 30
    (Firestore's limit for one "any of" query)."""
    out: dict[str, None] = {}
    for k in raw.split(","):
        k = " ".join(_WORD.findall(_fold(k)))[:40]
        if k:
            out[k] = None
    return list(out)[:30]


def query_words(q: str) -> list[str]:
    return [w[:15] for w in _WORD.findall(_fold(q)) if len(w) >= 3][:5]


def image_size(data: bytes) -> tuple[int, int] | None:
    """Width and height read from a JPEG, PNG, WebP or GIF's own header; None when it isn't a readable image."""
    try:
        if data[:8] == b"\x89PNG\r\n\x1a\n" and data[12:16] == b"IHDR":
            w, h = struct.unpack(">II", data[16:24])
        elif data[:4] == b"RIFF" and data[8:12] == b"WEBP":
            kind = data[12:16]
            if kind == b"VP8X" and len(data) >= 30:
                w, h = int.from_bytes(data[24:27], "little") + 1, int.from_bytes(data[27:30], "little") + 1
            elif kind == b"VP8L" and len(data) >= 25 and data[20] == 0x2F:
                bits = int.from_bytes(data[21:25], "little")
                w, h = (bits & 0x3FFF) + 1, ((bits >> 14) & 0x3FFF) + 1
            elif kind == b"VP8 " and data[23:26] == b"\x9d\x01\x2a":
                w, h = (x & 0x3FFF for x in struct.unpack("<HH", data[26:30]))
            else:
                return None
        elif data[:6] in (b"GIF87a", b"GIF89a"):
            w, h = struct.unpack("<HH", data[6:10])
        elif data[:2] == b"\xff\xd8":
            i = 2
            while True:
                while data[i] == 0xFF and data[i + 1] == 0xFF:  # fill bytes
                    i += 1
                if data[i] != 0xFF:
                    return None
                marker = data[i + 1]
                if 0xC0 <= marker <= 0xCF and marker not in (0xC4, 0xC8, 0xCC):  # start of frame
                    h, w = struct.unpack(">HH", data[i + 5:i + 9])
                    break
                i += 2 + struct.unpack(">H", data[i + 2:i + 4])[0]
        else:
            return None
    except (IndexError, struct.error):
        return None
    return (w, h) if w and h else None


_PICTURE_START = {"jpg": b"\xff\xd8\xff", "png": b"\x89PNG\r\n\x1a\n", "webp": b"RIFF", "gif": b"GIF8"}

# Programs are never accepted, whatever they are called: by the name's ending, and by how the bytes start.
PROGRAMS = frozenset("""apk apks xapk aab exe msi msix appx com scr pif bat cmd ps1 vbs vbe jse wsf wsh hta cpl dll sys drv
jar jad class dex so elf bin run sh bash command app dmg pkg deb rpm appimage ipa iso img lnk reg inf scf url chm gadget
docm dotm xlsm xltm xlam pptm potm ppsm""".split())
_PROGRAM_START = (b"MZ", b"\x7fELF", b"dex\n", b"#!", b"!<arch>", b"\xed\xab\xee\xdb", b"\xca\xfe\xba\xbe", b"\xfe\xed\xfa",
                  b"\xce\xfa\xed\xfe", b"\xcf\xfa\xed\xfe", b"L\x00\x00\x00\x01\x14\x02\x00")


def ending(name: str) -> str:
    """"Rain.HTML " -> "html". Dots and spaces at the end don't hide it: Windows drops them."""
    stem, dot, last = name.strip(" .").rpartition(".")
    return last.strip().lower() if dot and stem else ""


def program(data: bytes) -> bool:
    """Is this something a phone or computer would run (or a zip holding one, or a zip that can't be looked into)?"""
    if data.startswith(_PROGRAM_START):
        return True
    if data[:2] == b"PK":
        if not short_zip_list(data):
            return True
        try:
            with zipfile.ZipFile(io.BytesIO(data)) as z:
                inside = z.infolist()
        except Exception:  # noqa: BLE001 - a broken zip fails in many ways
            return True
        if len(inside) > 10_000 or sum(i.file_size for i in inside) > ZIP_MAX:
            return True  # zip bomb guard
        return any(ending(i.filename) in PROGRAMS or i.filename in ("AndroidManifest.xml", "META-INF/MANIFEST.MF") for i in inside)
    return False


# Characters that turn the reading direction round, so "fdp.exe" can look like "exe.pdf". Real right-to-left text
# doesn't need them, and the joiners Indian scripts use are not among them.
_TURN = re.compile("[\u202a-\u202e\u2066-\u2069]")


def clean_name(text: str) -> str:
    """A title or a file's name, without line breaks, hidden control characters and direction tricks."""
    return " ".join("".join(ch if ch.isprintable() or ch in "\u200c\u200d\u200e\u200f" else " " for ch in _TURN.sub("", text)).split())


def download_name(name: str, mime: str, file_name: str = "") -> str:
    """What a downloaded file is called. Its ending always follows what the file really is, never what somebody typed."""
    kind = MIME.get(mime, "other")
    if kind == "other":
        kind = ending(file_name) or ending(name)
        kind = kind if re.fullmatch(r"[a-z0-9]{1,8}", kind) and kind not in PROGRAMS else "file"
    base = re.sub(r'[\\/:*?"<>|]+', " ", clean_name(name))
    same = {"html": ("html", "htm"), "jpg": ("jpg", "jpeg")}.get(kind, (kind,))
    if ending(base) in same:
        base = base.strip(" .").rpartition(".")[0]
    return f"{base.strip(' .')[:100].strip(' .') or 'file'}.{kind}"


def _is_utf8(data: bytes) -> bool:
    """Looked at a piece at a time: turned into letters whole, a 25 MB file with one emoji takes 100 MB."""
    reader = codecs.getincrementaldecoder("utf-8")()
    try:
        for at in range(0, len(data), 1 << 20):
            reader.decode(data[at:at + (1 << 20)])
        reader.decode(b"", True)
    except UnicodeDecodeError:
        return False
    return True


def sniff(data: bytes, mime: str) -> bool:
    """Do the bytes really look like the declared kind?"""
    kind = MIME.get(mime)
    if kind == "pdf":
        return data[:5] == b"%PDF-"
    if kind in PICTURES:
        size = image_size(data) if data.startswith(_PICTURE_START[kind]) else None
        return size is not None and size[0] * size[1] <= MAX_PIXELS
    if kind == "other":
        return not program(data)
    if kind == "docx" or kind in SLIDES:
        if data[:4] != b"PK\x03\x04" or not short_zip_list(data):
            return False
        try:
            with zipfile.ZipFile(io.BytesIO(data)) as z:
                names = z.namelist()
                if len(names) > 2000 or sum(i.file_size for i in z.infolist()) > ZIP_MAX:
                    return False  # zip bomb guard
                if kind in SLIDES:  # a program inside (a macro) makes it another kind of file, which staff look at
                    return "ppt/presentation.xml" in names and not any(n.lower().endswith("vbaproject.bin") for n in names)
                return "word/document.xml" in names and z.getinfo("word/document.xml").file_size <= WORD_XML_MAX
        except zipfile.BadZipFile:
            return False
    if kind in WRITING:
        if not _is_utf8(data):
            return False
        return b"\x00" not in data and (kind != "html" or bool(re.search(rb"<[a-zA-Z!]", data)))
    return False


ZIP_MAX = 200 * 1024 * 1024  # what a zip or Word file may hold once opened
ZIP_LIST_MAX = 1024 * 1024  # the list of what is in a zip: 2,000 parts take about 200 KB


def short_zip_list(data: bytes) -> bool:
    """Whether a zip's list of parts is small enough to open. Python reads the whole list at once, so a 25 MB zip of half
    a million empty parts would take 250 MB. The size stands in the zip's end record; every place that looks like one
    counts, so a second, false record doesn't help. The very large kind of zip (zip64) is refused: no Word file is one."""
    tail = data[-(65535 + 22 + 20):]
    if b"PK\x06\x07" in tail:
        return False
    at = tail.find(b"PK\x05\x06")
    while at >= 0:
        size = tail[at + 12:at + 16]
        if len(size) == 4 and int.from_bytes(size, "little") > ZIP_LIST_MAX:
            return False
        at = tail.find(b"PK\x05\x06", at + 1)
    return True


TEXT_MAX = 5_000_000  # letters read from one file, the same as for a PDF (pdfread.py): several long books
WORD_XML_MAX = 20 * 1024 * 1024  # the text part of a Word file: a long book is about 5 MB


_WORD_PART = re.compile(r"<(?:w:t(?: [^<>]*)?>([^<]*)|/w:p>)")


def _word_xml(data: bytes) -> str:
    """The text part of a Word file, never more than WORD_XML_MAX whatever the file says about its own size."""
    with zipfile.ZipFile(io.BytesIO(data)) as z, z.open("word/document.xml") as f:
        return f.read(WORD_XML_MAX).decode("utf-8", "ignore")


_SLIDE = re.compile(r"ppt/slides/slide(\d+)\.xml")
_SLIDE_PART = re.compile(r"<(?:a:t(?: [^<>]*)?>([^<]*)|/a:p>|a:br[ />])")
SLIDES_MAX = 500


def _slides(data: bytes):
    """The XML of each slide with its number, one at a time. Hidden slides are left out, as on the phone; the speaker's
    notes are never read. All together never more than WORD_XML_MAX, whatever the file says about its own size."""
    with zipfile.ZipFile(io.BytesIO(data)) as z:
        found = sorted((int(m.group(1)), n) for n in z.namelist() if (m := _SLIDE.fullmatch(n)))
        room = WORD_XML_MAX
        for number, name in found[:SLIDES_MAX]:
            with z.open(name) as f:
                xml = f.read(room)
            room -= len(xml)
            if not re.search(rb'<p:sld\b[^>]*\bshow="(?:0|false)"', xml[:4096]):
                yield number, xml.decode("utf-8", "ignore")
            if room <= 0:
                return


_SILENT = (b"script", b"style", b"template", b"noscript", b"svg")  # what is inside these isn't the page's words
_SILENT_END = {tag: re.compile(rb"</" + tag, re.I) for tag in _SILENT}
_BREAKS = re.compile(rb"/?(?:p|div|br|li|ul|ol|h[1-6]|tr|td|th|table|section|article|header|footer|title|blockquote|pre|button|option)\b", re.I)
_TAG = re.compile(rb"[a-zA-Z]+")
TAGS_MAX = 500_000  # tags read from one web page; a very long page has some ten thousand
_one_page = threading.Lock()  # one web page at a time, as for PDFs (pdfread.py)


def html_text(page: bytes) -> str:
    """The words a web page shows. Nothing in it is run. One pass from "<" to "<", so the time grows only with its size,
    and only the words are kept, never more than TEXT_MAX of them; words a script writes later aren't found."""
    at = page.find(b"<")
    out = [page[:at if at >= 0 else len(page)][:TEXT_MAX]]
    room = TEXT_MAX - len(out[0])
    for _ in range(TAGS_MAX):
        if at < 0 or room <= 0:
            break
        gap = b"\n\n" if _BREAKS.match(page, at + 1) else b" "
        if page.startswith(b"<!--", at):
            end = page.find(b"-->", at + 2)
            if end < 0:
                break
            start, at = end + 3, page.find(b"<", end + 3)
        else:
            following = page.find(b"<", at + 1)
            end = page.find(b">", at, following if following >= 0 else len(page))
            tag = _TAG.match(page, at + 1)
            silent = _SILENT_END.get(tag.group().lower()) if tag else None
            if silent and page[end - 1:end] != b"/":
                closing = silent.search(page, at + 1)
                if not closing:
                    break
                at = closing.start()
                continue
            start, at = end + 1 if end >= 0 else following, following
        words = page[start:at if at >= 0 else len(page)][:room] if start >= 0 else b""
        out.append((gap + words)[:room])
        room -= len(out[-1])
    return html.unescape(b"".join(out).decode("utf-8", "ignore"))


_SCRIPT = re.compile(r"<script\b[^>]*>(.*?)</script>", re.I | re.S | re.A)
_STYLE = re.compile(r"<style\b.*?</style>", re.I | re.S | re.A)
_TAGS = re.compile(r"<[^>]*>")
# A tag that starts or ends a line of its own on the page.
_BLOCK = re.compile(r"</?(?:title|h[1-6]|p|div|li|button|br|section|header|footer|nav|tr|td|th|label|option)\b[^>]*>", re.I | re.A)
_SHOWN = re.compile(r"\b(?:alt|title|placeholder|aria-label|content)\s*=\s*\"([^\"]{4,200})\"", re.I | re.A)
_COMMENT = re.compile(r"/\*([\s\S]{4,600}?)\*/|(?:^|\s)//([^\n]{4,200})|^\s*#([^\n]{4,200})", re.M | re.A)
_STRING = re.compile(r"\"([^\"\n]{4,300})\"|'([^'\n]{4,300})'|`([^`]{4,2000})`")
# Words as people write them: a capital at the start or a space inside, and nothing that belongs to code.
_SENTENCE = re.compile(r"(?=[A-Z]|\S+\s)[^{}=;<>_#/\\]*[A-Za-z]{3}[^{}=;<>_#/\\]*", re.A)
_JSX = re.compile(r">\s*([A-Z][A-Za-z ,.!?']{3,120})\s*</", re.A)
_CODE_READ = 400_000
# The other files of a page, in one block at its end (OwnFiles.kt in the app, posted() in the panel).
_OWN = "\n<script type=\"application/x-folenzo-files\">\n"
_LIBRARY = re.compile(r"[.-]min\.m?js$|(?:^|/)(?:lib|libs|vendor)/", re.A)


def _own_files(block: str) -> list[tuple[str, str]]:
    """The scripts and pages a pin brings along, as (what it is, its words). Not libraries: they say nothing about the pin."""
    out: list[tuple[str, str]] = []
    room = _CODE_READ
    for line in block.split("\n"):
        name, _, packed = line.partition(" ")
        path = unquote_plus(name).lower()
        kind = {"js": "js", "mjs": "js", "html": "html", "htm": "html"}.get(path.rpartition(".")[2])
        if not kind or _LIBRARY.search(path) or len(packed) // 4 * 3 > room:
            continue
        try:
            text = base64.b64decode(packed, validate=True).decode("utf-8", "ignore")
        except ValueError:
            continue
        room -= len(text)
        out.append((kind, text))
    return out


def said_in_code(code: str, kind: str) -> str:
    """What a piece of code says to the people who use it: its title, headings, buttons and other words on the page, the
    sentences in its script and its comments, also in the other scripts and pages it brings along. Not its names, tags, colours
    or addresses. The same as Hashtags.saidInCode in the app."""
    page, own, block = code.rpartition(_OWN)
    if own:
        return "\n".join([said_in_code(page, kind), *(said_in_code(text, k) for k, text in _own_files(block))])
    code = code[:_CODE_READ]
    out: list[str] = []

    def script(t: str) -> None:
        out.extend(next((g for g in m.groups("") if g.strip()), "") + "." for m in _COMMENT.finditer(t))
        strings = (re.sub(r"\$\{[^}]*\}|\\.", " ", _TAGS.sub(" ", next(filter(None, m.groups("")), ""))) for m in _STRING.finditer(t))
        out.extend(s + "." for s in strings if _SENTENCE.fullmatch(s.strip()))
        out.extend(m.group(1) for m in _JSX.finditer(t))

    if kind != "html":
        script(code)
    else:
        for m in _SCRIPT.finditer(code):
            if len(m.group(1)) < _CODE_READ // 2 and not m.group(1).startswith("data:"):
                script(m.group(1))
        out.extend(m.group(1) for m in _SHOWN.finditer(code))
        out.append(re.sub(r"&[a-z#0-9]+;", " ", _TAGS.sub(" ", _BLOCK.sub("\n", _STYLE.sub(" ", _SCRIPT.sub(" ", code))))))
    return "\n".join(out)


def extract_blocks(data: bytes, mime: str, page_limit: int = 400, lines: bool = False) -> list[dict]:
    """Paragraph blocks of the publication's text, used for hashtags, search words and counts. [lines]: a paragraph keeps its
    line ends, so a heading stays a line of its own."""
    kind = MIME.get(mime)
    texts: list[tuple[int | None, str]] = []
    if kind in ("txt", "md"):
        texts = [(None, data[:TEXT_MAX].decode("utf-8", "ignore"))]
    elif kind == "html":
        with _one_page:
            texts = [(None, html_text(data))]
    elif kind == "pdf":
        texts = [(i + 1, t) for i, t in enumerate(pdfread.pages(data, "text", page_limit))]
    elif kind == "docx":
        # One pass from tag to tag, so the time grows only with the size of the file, and only the words are kept.
        out, letters = [], 0
        for m in _WORD_PART.finditer(_word_xml(data)):
            out.append(m.group(1) if m.group(1) is not None else "\n")
            letters += len(out[-1])
            if letters >= TEXT_MAX:
                break
        texts = [(None, "".join(out))]
    elif kind in SLIDES:
        letters = 0
        for number, xml in _slides(data):
            out = []
            for m in _SLIDE_PART.finditer(xml):
                out.append(html.unescape(m.group(1)) if m.group(1) is not None else "\n\n")
                letters += len(out[-1])
                if letters >= TEXT_MAX:
                    break
            texts.append((number, "".join(out)))
            if letters >= TEXT_MAX:
                break
    blocks = []
    for page, text in texts:
        for para in re.split(r"\n\s*\n|\r\n\r\n", text.replace("\r\n", "\n")):
            para = "\n".join(filter(None, (" ".join(x.split()) for x in para.split("\n")))) if lines else " ".join(para.split())
            if len(para) >= 3:
                blocks.append({"id": f"b{len(blocks)}", "text": para[:4000], "page": page})
            if len(blocks) >= 5000:
                return blocks
    return blocks


def _count(pattern, text) -> int:
    """How often it is there, counted one by one: a list of all of them could take hundreds of MB."""
    return sum(1 for _ in re.finditer(pattern, text, re.I))


def file_facts(data: bytes, mime: str, page_limit: int = 400) -> dict:
    """How many tables and pictures a file has, for its details. None: not known. A PDF only draws lines and words, so
    its tables can't be counted this way."""
    kind = MIME.get(mime)
    if kind == "html":
        return {"tables": _count(rb"<table\b", data), "pictures": _count(rb"<img\b", data)}
    if kind in WRITING:
        return {"tables": 0, "pictures": 0}
    if kind in PICTURES:
        return {"tables": None, "pictures": 1}
    if kind == "docx":
        xml = _word_xml(data)
        return {"tables": _count(r"<w:tbl[ >]", xml), "pictures": _count(r"<(?:a:blip|v:imagedata)[ >/]", xml)}
    if kind in SLIDES:
        tables = pictures = 0
        for _, xml in _slides(data):
            tables += _count(r"<a:tbl[ >/]", xml)
            pictures += _count(r"<p:pic[ >/]", xml)
        return {"tables": tables, "pictures": pictures}
    if kind == "pdf":
        return {"tables": None, "pictures": sum(pdfread.pages(data, "pictures", page_limit))}
    return {"tables": None, "pictures": None}


def official_link(text: str) -> bool:
    """A website or an email address, the two things staff can check a community by."""
    t = text.strip()
    return bool(re.fullmatch(r"(?:https?://)?(?:[\w-]+\.)+[a-zA-Z]{2,}(?:[/?#]\S*)?", t) or _EMAIL.fullmatch(t))


_EMAIL = re.compile(r"\b[\w.+-]+@[\w-]+\.[\w.-]+\b")
_PHONE = re.compile(r"(?<!\d)(?:\+?91[\s-]?)?[6-9]\d{4}[\s-]?\d{5}(?!\d)")
_AADHAAR = re.compile(r"(?<!\d)\d{4}[\s-]?\d{4}[\s-]?\d{4}(?!\d)")
_PAN = re.compile(r"\b[A-Z]{5}\d{4}[A-Z]\b")
_CARD = re.compile(r"(?<!\d)(?:\d[\s-]?){13,19}(?!\d)")
_ABUSE = {"idiot", "stupid", "bastard", "fuck", "fucking", "shit", "bitch", "chutiya", "madarchod", "bhenchod", "harami"}


def redact(question: str) -> str:
    """Personal identifiers never reach a publisher: the question keeps its meaning without them."""
    q = " ".join(question.split())
    q = _EMAIL.sub("[email]", q)
    q = _CARD.sub("[number]", q)
    q = _AADHAAR.sub("[id number]", q)
    q = _PHONE.sub("[phone]", q)
    q = _PAN.sub("[id number]", q)
    return q


def abusive(text: str) -> bool:
    return any(w in _ABUSE for w in re.findall(r"[a-z]+", text.lower()))
