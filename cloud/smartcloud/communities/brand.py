"""The name and the logo, in one place. Admins change both in the panel (App > Name and logo, config/brand); everything that
shows them asks here: the app through GET /v1/c/app/look, the web pages, the policies, notifications and the panel.

The logo is one shape in one colour, so it can follow light and dark. Only its outline is kept, as numbers: a picture file
never reaches the server or a phone, so nothing in it can run or load anything.

These never change with the name, because phones and links out there depend on them: the app's id (app.smartconvo), dore://
links, the Google project and its service addresses.
"""

import re

NAME = "folenzo"
VIEW = "0 0 96 96"
PATH = (
    "M12,79.05v-31.05c0,-19.882 16.118,-36 36,-36h36v36c0,19.882 -16.118,36 -36,36h-31.05l19.5,-19.5h19.55c1.933,0 3.5,-1.567"
    " 3.5,-3.5c0,-1.933 -1.567,-3.5 -3.5,-3.5l-12.55,0l5,-5h20.55c1.933,0 3.5,-1.567 3.5,-3.5c0,-1.933 -1.567,-3.5 "
    "-3.5,-3.5h-13.55l8.025,-8.025c1.367,-1.367 1.367,-3.583 0,-4.95c-1.367,-1.367 -3.583,-1.367 -4.95,0z"
)
PATH_MAX = 12_000
_NAME = re.compile(r"[A-Za-z0-9](?:[A-Za-z0-9 &.'-]{0,18}[A-Za-z0-9.])")  # letters the handwritten heading can draw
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


CHECKS = {"name": good_name, "view": good_view, "path": good_path,
          "old_name": good_name, "old_view": good_view, "old_path": good_path}
SAY = {
    "name": "Use 2 to 20 letters or numbers for the name. Spaces, dots, dashes, & and ' are fine inside it.",
    "view": "That logo has no usable size.",
    "path": "That logo can't be drawn. Use an SVG with one shape in one colour.",
}
DEFAULT = {"name": NAME, "view": VIEW, "path": PATH, "old_name": NAME, "old_view": VIEW, "old_path": PATH}


def now() -> dict:
    """What is shown at this moment: name, view and path."""
    from . import config
    b = config.get("brand")
    return {k: b[k] for k in ("name", "view", "path")}


def name() -> str:
    return now()["name"]


def change(before: dict, value: dict) -> dict:
    """The new name and logo, with the ones they replace beside them, for "Go back" in the panel."""
    for k in ("name", "view", "path"):
        if k in value and not CHECKS[k](value[k]):
            raise ValueError(SAY[k])
    after = {k: value.get(k, before[k]) for k in ("name", "view", "path")}
    if all(after[k] == before[k] for k in after):
        return before
    return {**after, **{f"old_{k}": before[k] for k in after}}


def svg() -> str:
    """The logo and the name for a web page, in the page's own text colour."""
    import html
    b = now()
    return (f'<div class="logo"><svg viewBox="{html.escape(b["view"])}" aria-hidden="true"><path fill="currentColor" fill-rule="evenodd" '
            f'd="{html.escape(b["path"])}"/></svg>{html.escape(b["name"])}</div>')
