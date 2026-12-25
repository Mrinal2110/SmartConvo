"""The name and the logo, in one place. Admins change both in the panel (App > Name and logo, config/brand); everything that
shows them asks here: the app through GET /v1/c/app/look, the web pages, the policies, notifications and the panel.

There are two drawings (Bru, 25 Dec): the symbol, which is the app's icon and stands nowhere else, and the name drawn in its own letters. The second may be missing: then the name stands
in the app's own type. A new name drops the drawn one, unless a new drawing comes with it, so the two never say different things.

A drawing is one shape in one colour, so it can follow light and dark. Only its outline is kept, as numbers: a picture file
never reaches the server or a phone, so nothing in it can run or load anything.

These don't change with the name in the panel, because phones and links out there depend on them: the app's id
(com.folenzo.app), folenzo:// links, the Google project and its service addresses.
"""

import re

NAME = "folenzo"
VIEW = "0 0 96 96"
PATH = (
    "M7.98 10.69L19.34 10.69L19.34 0L66.51 0L88.02 21.35L88.02 85.39L76.7 85.39L76.7 96L7.98 96ZM13.37 16L19.34 16L19.34 "
    "28.02L24.64 28.02L24.64 5.22L62.69 5.22L62.69 25.28L82.67 25.28L82.67 80L24.64 80L24.64 73.45L19.34 73.45L19.34 "
    "85.39L71.4 85.39L71.4 90.69L13.37 90.69ZM68.08 8.95L79.19 19.9L68.08 19.9ZM19.34 32L54.2 32L46.49 39.96L27.88 "
    "39.96L27.88 48L39.98 48L35.92 52.23L39.73 55.96L27.88 55.96L27.88 69.39L19.34 69.39ZM50.84 42.86L53.41 45.6L46.78 "
    "52.23L53.41 58.86L50.84 61.68L41.47 52.23ZM61.37 39.67L65.22 39.67L57.97 64.75L54.2 64.75ZM68.46 42.86L77.95 52.23L68.46"
    " 61.68L65.97 58.86L72.56 52.23L65.97 45.6Z"
)
WORD_VIEW = "0 0 407.41 96"
WORD_PATH = (
    "M9.89 15.9L25.41 0L25.41 15.9ZM25.41 0L39.55 0L39.55 12.89L31.42 12.89ZM9.89 15.9L25.41 28.79L39.05 28.79L39.05 "
    "40.43L25.41 40.43L25.41 94.12L9.89 94.12L9.89 40.43L0 40.43L0 28.79L9.89 28.79ZM75.54 27.04C94.03 27.04 108.02 41.17 "
    "108.02 61.71C108.02 81.67 94.03 95.87 75.54 95.87C56.54 95.87 42.81 81.67 42.81 61.71C42.81 41.17 56.54 27.04 75.54 "
    "27.04ZM75.54 39.3C87.22 39.3 91.99 50.62 91.99 61.52C91.99 72.41 87.22 83.55 75.54 83.55C63.04 83.55 58.7 72.41 58.7 "
    "61.52C58.7 50.62 63.04 39.3 75.54 39.3ZM117.53 15.9L133.17 0.13L133.17 15.9ZM117.53 15.9L133.17 28.79L133.17 "
    "94.12L117.53 94.12ZM206.14 65.52L158.77 65.52C159.58 76.54 164.9 83.73 177.73 83.73C183.18 83.73 187.62 79.42 190.06 "
    "75.16L204.83 75.16C201.51 88.37 190.12 95.87 175.1 95.87C159.08 95.87 143.06 84.23 143.06 61.83C143.06 39.24 159.08 "
    "27.04 173.98 27.04C193.5 27.04 206.14 39.24 206.14 65.52ZM158.77 55.2L190 55.2C189.56 46.25 184.62 38.99 174.92 "
    "38.99C164.9 38.99 160.21 46.25 158.77 55.2ZM215.66 28.79L230.8 28.79L230.8 38.49C236.06 30.1 243.94 27.04 250.45 "
    "27.04C263.53 27.04 273.17 34.61 273.17 51.5L273.17 94.12L257.71 94.12L257.71 53.32C257.71 46.69 253.71 40.37 246.32 "
    "40.37C237.25 40.37 231.24 46.31 231.24 57.2L231.24 94.12L215.66 94.12ZM285.25 28.79L335.56 28.79L335.56 40.8L301.71 "
    "81.23L337.06 81.23L337.06 94.12L282.87 94.12L282.87 82.36L317.04 41.43L285.25 41.43ZM375.24 27.04C393.23 27.04 407.41 "
    "40.92 407.41 61.71C407.41 81.61 393.23 96 375.24 96C356.12 96 342.2 81.61 342.2 61.71C342.2 40.92 356.12 27.04 375.24 "
    "27.04ZM375.24 39.24C386.3 39.24 391.51 50.37 391.51 61.64C391.51 72.54 386.3 83.55 375.24 83.55C362.68 83.55 358.03 "
    "72.54 358.03 61.64C358.03 50.37 362.68 39.24 375.24 39.24Z"
)
PATH_MAX = 12_000
_NAME = re.compile(r"[A-Za-z0-9](?:[A-Za-z0-9 &.'-]{0,18}[A-Za-z0-9.])")
_NUMBER = r"-?(?:\d+\.?\d*|\.\d+)(?:e-?\d+)?"
_TOKEN = re.compile(rf"[MmLlHhVvCcSsQqTtAaZz]|{_NUMBER}")
_TAKES = {"m": 2, "l": 2, "h": 1, "v": 1, "c": 6, "s": 4, "q": 4, "t": 2, "a": 7, "z": 0}


def good_name(value: object) -> bool:
    return isinstance(value, str) and bool(_NAME.fullmatch(value)) and "  " not in value


def good_view(value: object) -> bool:
    if not isinstance(value, str) or len(value) > 80:
        return False
    parts = value.split(" ")
    return len(parts) == 4 and all(re.fullmatch(_NUMBER, p) for p in parts) and all(0 < float(p) <= 100_000 for p in parts[2:])


def good_path(value: object) -> bool:
    """A drawing every phone can read: known commands, each with as many numbers as it takes."""
    if not isinstance(value, str) or not 4 <= len(value) <= PATH_MAX or value[0] not in "Mm":
        return False
    if "".join(_TOKEN.findall(value)) != re.sub("[ ,]", "", value):
        return False
    for step in re.findall(r"[A-Za-df-z][^A-Za-df-z]*", value):
        n, takes = len(re.findall(_NUMBER, step[1:])), _TAKES[step[0].lower()]
        if (n if not takes else n % takes or not n):
            return False
    return True


def _or_none(check):
    return lambda value: value == "" or check(value)


KEYS = ("name", "view", "path", "word_view", "word_path")
CHECKS = {"name": good_name, "view": good_view, "path": good_path, "word_view": _or_none(good_view), "word_path": _or_none(good_path)}
CHECKS |= {f"old_{k}": CHECKS[k] for k in KEYS}
SAY = {
    "name": "Use 2 to 20 letters or numbers for the name. Spaces, dots, dashes, & and ' are fine inside it.",
    "view": "That drawing has no usable size.",
    "path": "That drawing can't be used. Choose an SVG with one shape in one colour.",
}
DEFAULT = {"name": NAME, "view": VIEW, "path": PATH, "word_view": WORD_VIEW, "word_path": WORD_PATH}
DEFAULT |= {f"old_{k}": DEFAULT[k] for k in KEYS}


def now() -> dict:
    """What is shown at this moment: the name, the symbol, and the drawn name if there is one."""
    from . import config
    b = config.get("brand")
    return {k: b[k] for k in KEYS}


def name() -> str:
    return now()["name"]


def change(before: dict, value: dict) -> dict:
    """The new name and logo, with the ones they replace beside them, for "Go back" in the panel."""
    for k in KEYS:
        if k in value and not CHECKS[k](value[k]):
            raise ValueError(SAY[k.removeprefix("word_")])
    after = {k: value.get(k, before[k]) for k in KEYS}
    if not (after["word_view"] and after["word_path"]) or (after["name"] != before["name"] and "word_path" not in value):
        after["word_view"] = after["word_path"] = ""
    if all(after[k] == before[k] for k in KEYS):
        return before
    return {**after, **{f"old_{k}": before[k] for k in KEYS}}


def svg() -> str:
    """The name for a web page, in the page's own text colour."""
    import html
    b = now()
    said = html.escape(b["name"])
    word = (f'<svg viewBox="{html.escape(b["word_view"])}" aria-hidden="true"><path fill="currentColor" fill-rule="evenodd" '
            f'd="{html.escape(b["word_path"])}"/></svg>') if b["word_path"] else said
    return f'<div class="logo" role="img" aria-label="{said}">{word}</div>'
