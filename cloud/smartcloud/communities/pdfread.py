"""Reads one PDF in a process of its own, with a limit on time and memory, so a broken or huge file can only cost its own
process. Run as a script it imports nothing from folenzo: the PDF comes in on stdin and one line of JSON per page goes out."""

import json
import subprocess
import sys
import threading

CPU_SECONDS = 15
WALL_SECONDS = 30
MEMORY = 384 * 1024 * 1024
PAGE_CHARS = 200_000   # a dense printed page is about 6,000
TOTAL_CHARS = 5_000_000

_one = threading.Lock()  # one at a time, so several files at once can't add up to the memory of the whole server


class Busy(ValueError):
    """Other files are being read; this one was not looked at."""


def pages(data: bytes, what: str, page_limit: int) -> list:
    """What each page holds: its "text", or how many "pictures". Raises ValueError when nothing could be read in the
    limits; when the limits end it part way, the text of the pages before that is kept."""
    if not _one.acquire(timeout=WALL_SECONDS):
        raise Busy("busy reading other files")
    try:
        try:
            done = subprocess.run([sys.executable, "-I", __file__, what, str(page_limit)], input=data, env={},
                                  stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, timeout=WALL_SECONDS)
            out, whole = done.stdout, done.returncode == 0
        except subprocess.TimeoutExpired as e:
            out, whole = e.stdout or b"", False
    finally:
        _one.release()
    lines = out.split(b"\n")[:-1]  # the part after the last line end was cut off
    if not whole and (what != "text" or not lines):
        raise ValueError("this PDF can't be read within the limits")
    return [json.loads(line) for line in lines]


def _child(what: str, page_limit: int) -> None:
    import resource
    resource.setrlimit(resource.RLIMIT_CPU, (CPU_SECONDS, CPU_SECONDS))
    resource.setrlimit(resource.RLIMIT_AS, (MEMORY, MEMORY))
    resource.setrlimit(resource.RLIMIT_CORE, (0, 0))
    import pypdfium2 as pdfium
    import pypdfium2.raw as raw
    pdf = pdfium.PdfDocument(sys.stdin.buffer.read())
    total = 0
    for i in range(min(len(pdf), page_limit)):
        page = pdf[i]
        if what == "text":
            tp = page.get_textpage()
            found = tp.get_text_range(0, min(tp.count_chars(), PAGE_CHARS))
            tp.close()
            total += len(found)
        else:
            found = sum(1 for _ in page.get_objects(filter=[raw.FPDF_PAGEOBJ_IMAGE], max_depth=4))
        page.close()
        sys.stdout.write(json.dumps(found) + "\n")
        sys.stdout.flush()
        if total > TOTAL_CHARS:
            break


if __name__ == "__main__":
    _child(sys.argv[1], int(sys.argv[2]))
