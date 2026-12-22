"""Plain rules with no Firebase in them, so they are tested on their own: handles, look-alike names,
search words, file checks, question clean-up, and the server's own decision on a forwarded question."""

import io
import re
import unicodedata
import zipfile

HANDLE = re.compile(r"^[a-z0-9_]{3,30}$")
RESERVED = {
    "admin", "administrator", "dore", "docre", "smartconvo", "support", "help", "helpdesk", "official",
    "moderator", "mod", "mods", "root", "system", "api", "www", "team", "security", "verified", "null",
    "undefined", "about", "settings", "me", "feed", "search", "login", "signup", "privacy", "terms",
    "grievance", "legal", "abuse", "report", "staff", "google", "firebase", "android",
}

# Publication files: kinds the phone's import already reads. Checked by the first bytes, not the name.
MIME = {
    "application/pdf": "pdf",
    "text/plain": "txt",
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document": "docx",
    "image/jpeg": "jpg",
    "image/png": "png",
}
MAX_FILE = 25 * 1024 * 1024
MAX_TEXT_UPDATE = 20_000


def clean_handle(raw: str) -> str:
    return raw.strip().lstrip("@").lower()


def handle_problem(handle: str, official: bool = False) -> str | None:
    """official: dore's own communities, made by staff in the Console, may use the reserved names."""
    if not HANDLE.match(handle):
        return "Handles use 3 to 30 lowercase letters, digits or _."
    if official:
        return None
    if handle in RESERVED or handle.startswith(("dore", "docre", "smartconvo")) or any(
            handle.startswith(r) and len(handle) - len(r) <= 2 for r in ("admin", "official", "support")):
        return "This handle is reserved."
    return None


def handle_from_name(name: str, suffix: str) -> str:
    """A hidden handle for a community made by name only (Bru, 19 Dec: communities show just a name). The name's
    letters and digits joined by _, cut to fit, then "_" and [suffix], so two "Green Valley School"s both work."""
    base = "_".join(re.findall(r"[a-z0-9]+", _fold(name)))[: 30 - len(suffix) - 1].strip("_") or "community"
    if base in RESERVED or base.startswith(("dore", "docre", "smartconvo", "admin", "official", "support")):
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


def sniff(data: bytes, mime: str) -> bool:
    """Do the bytes really look like the declared kind?"""
    kind = MIME.get(mime)
    if kind == "pdf":
        return data[:5] == b"%PDF-"
    if kind == "jpg":
        return data[:3] == b"\xff\xd8\xff"
    if kind == "png":
        return data[:8] == b"\x89PNG\r\n\x1a\n"
    if kind == "docx":
        if data[:4] != b"PK\x03\x04":
            return False
        try:
            with zipfile.ZipFile(io.BytesIO(data)) as z:
                names = z.namelist()
                if len(names) > 2000 or sum(i.file_size for i in z.infolist()) > 200 * 1024 * 1024:
                    return False  # zip bomb guard
                return "word/document.xml" in names
        except zipfile.BadZipFile:
            return False
    if kind == "txt":
        try:
            data.decode("utf-8")
        except UnicodeDecodeError:
            return False
        return b"\x00" not in data
    return False


def extract_blocks(data: bytes, mime: str, page_limit: int = 400) -> list[dict]:
    """Paragraph blocks of the publication's text, used only by the server's question check."""
    kind = MIME.get(mime)
    texts: list[tuple[int | None, str]] = []
    if kind == "txt":
        texts = [(None, data.decode("utf-8"))]
    elif kind == "pdf":
        import pypdfium2 as pdfium
        pdf = pdfium.PdfDocument(data)
        try:
            for i in range(min(len(pdf), page_limit)):
                page = pdf[i]
                tp = page.get_textpage()
                texts.append((i + 1, tp.get_text_range()))
                tp.close()
                page.close()
        finally:
            pdf.close()
    elif kind == "docx":
        with zipfile.ZipFile(io.BytesIO(data)) as z:
            xml = z.read("word/document.xml").decode("utf-8", "ignore")
        paras = re.findall(r"<w:p[ >].*?</w:p>", xml, flags=re.S)
        texts = [(None, "\n".join("".join(re.findall(r"<w:t[^>]*>([^<]*)</w:t>", p)) for p in paras))]
    blocks = []
    for page, text in texts:
        for para in re.split(r"\n\s*\n|\r\n\r\n", text.replace("\r\n", "\n")):
            para = " ".join(para.split())
            if len(para) >= 3:
                blocks.append({"id": f"b{len(blocks)}", "text": para[:4000], "page": page})
            if len(blocks) >= 5000:
                return blocks
    return blocks


def file_facts(data: bytes, mime: str, page_limit: int = 400) -> dict:
    """How many tables and pictures a file has, for its details. None: not known. A PDF only draws lines and words, so
    its tables can't be counted this way."""
    kind = MIME.get(mime)
    if kind == "txt":
        return {"tables": 0, "pictures": 0}
    if kind in ("jpg", "png"):
        return {"tables": None, "pictures": 1}
    if kind == "docx":
        with zipfile.ZipFile(io.BytesIO(data)) as z:
            xml = z.read("word/document.xml").decode("utf-8", "ignore")
        return {"tables": len(re.findall(r"<w:tbl[ >]", xml)), "pictures": len(re.findall(r"<(?:a:blip|v:imagedata)[ >/]", xml))}
    if kind == "pdf":
        import pypdfium2 as pdfium
        import pypdfium2.raw as raw
        pdf = pdfium.PdfDocument(data)
        try:
            n = 0
            for i in range(min(len(pdf), page_limit)):
                page = pdf[i]
                n += sum(1 for _ in page.get_objects(filter=[raw.FPDF_PAGEOBJ_IMAGE], max_depth=4))
                page.close()
            return {"tables": None, "pictures": n}
        finally:
            pdf.close()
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


def judge_question(question: str, title: str, blocks: list[dict], read=None) -> dict:
    """The server's own check before a note reaches a publisher; the phone's verdict is only advisory.

    found     -> the publication does answer it (the answer goes back to the asker, no note)
    related   -> it shares meaningful words with the publication or its title: note allowed
    unclear   -> no shared words: no note unless the asker confirms it is about this publication
    """
    from ..expand import expand
    from ..research import Block, Index, research
    from ..text import stems

    q_stems = set(stems(question))
    if not q_stems:
        return {"verdict": "unclear"}
    doc_blocks = [Block(b["id"], b["text"], b.get("page")) for b in blocks]
    if doc_blocks and read is not None:
        hits = research(question, doc_blocks, top_k=3, nearby=0)
        if hits:
            by_id = {b.id: b for b in doc_blocks}
            result = read(question, [by_id[h.block_id].text[:4000] for h in hits])
            ans = result.get("answer")
            # Only a clear reader answer stops the note: low confidence alone never proves "found".
            if ans and ans.get("margin", 0) >= 2.0 and len(ans.get("text", "")) >= 1:
                hit = hits[ans["passage"]]
                return {"verdict": "found", "answer": ans["text"], "block_id": hit.block_id,
                        "page": by_id[hit.block_id].page}
    vocab: set[str] = set(stems(title))
    if doc_blocks:
        idx = Index(doc_blocks)
        vocab |= set(idx.idf)
    asked = set(q_stems)
    for v in expand(question)[:8]:
        asked |= set(stems(v.query))
    shared = {w for w in asked & vocab if len(w) > 2}
    return {"verdict": "related" if shared else "unclear", "shared": sorted(shared)[:10]}
