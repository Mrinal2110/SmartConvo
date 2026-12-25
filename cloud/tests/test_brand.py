"""The name and the logo live in one place, and only a plain one-shape drawing gets in."""

import time

import pytest

from smartcloud.communities import brand, config, legal, rules


def test_the_starting_name_and_logo_are_good():
    assert all(brand.CHECKS[k](v) for k, v in brand.DEFAULT.items())


@pytest.mark.parametrize("name", ["", "a", " folenzo", "x" * 21, "<b>hi</b>", 'a"b', "a  b", "नमस्ते", "two\nlines", None, 5])
def test_a_wrong_name_is_refused(name):
    with pytest.raises(ValueError):
        brand.change(brand.DEFAULT, {"name": name})


@pytest.mark.parametrize("path", ["", "L1 1", "M1", "M1 2 3", "M0 0z<script>", 'M0 0"/>', "M0 0C1 2 3", "M0 0z5", "M0 0k3", "M1,2 url(x)", "M0 0 1e", None])
def test_a_drawing_that_is_not_only_an_outline_is_refused(path):
    with pytest.raises(ValueError):
        brand.change(brand.DEFAULT, {"path": path})


@pytest.mark.parametrize("view", ["0 0 0 96", "0 0 96", "a b c d", "0 0 -4 9", '0 0 9 9"', None])
def test_a_drawing_without_a_size_is_refused(view):
    with pytest.raises(ValueError):
        brand.change(brand.DEFAULT, {"view": view})


def test_a_long_drawing_is_checked_quickly():
    t = time.monotonic()
    assert not brand.good_path("M" + "1" * (brand.PATH_MAX - 2) + "!")
    assert time.monotonic() - t < 1


def test_a_change_remembers_the_one_before_and_can_go_back():
    new = brand.change(brand.DEFAULT, {"name": "Leaf & Co", "path": "M0 0h9v9z", "view": "0 0 9 9"})
    assert (new["name"], new["old_name"], new["old_path"]) == ("Leaf & Co", brand.NAME, brand.PATH)
    back = brand.change(new, {k: new[f"old_{k}"] for k in brand.KEYS})
    assert (back["name"], back["path"], back["word_path"], back["old_name"]) == (brand.NAME, brand.PATH, brand.WORD_PATH, "Leaf & Co")
    assert brand.change(back, {"name": brand.NAME}) is back


def test_a_drawn_name_never_says_an_older_name():
    assert brand.change(brand.DEFAULT, {"name": "Leaf"})["word_path"] == ""
    both = brand.change(brand.DEFAULT, {"name": "Leaf", "word_view": "0 0 9 3", "word_path": "M0 0h9v3z"})
    assert both["word_path"] == "M0 0h9v3z"
    assert brand.change(brand.DEFAULT, {"path": "M0 0h9v9z"})["word_path"] == brand.WORD_PATH  # only the symbol changed
    assert brand.change(brand.DEFAULT, {"word_path": ""})["word_view"] == ""


def test_everything_reads_the_name_of_today(monkeypatch):
    new = brand.change(brand.DEFAULT, {"name": "Tom & Jo", "word_path": "M0 0h9v9z", "word_view": "0 0 9 9"})
    monkeypatch.setitem(config._cache, "brand", (time.monotonic(), config._merge(brand.DEFAULT, new)))
    page = legal.page("privacy", config.DEFAULTS["legal"]["privacy"])
    assert "Privacy policy · Tom &amp; Jo" in page and "{name}" not in page and "what Tom &amp; Jo collects" in page
    assert 'd="M0 0h9v9z"' in brand.svg() and 'aria-label="Tom &amp; Jo"' in brand.svg()
    assert rules.handle_problem("tomjo_help") and rules.handle_problem("folenzo_help") and rules.handle_problem("folenzo_help")
    assert rules.handle_problem("tomato") is None


def test_a_broken_stored_logo_falls_back_to_the_built_in_one():
    assert config._merge(brand.DEFAULT, {"name": "Leaf", "path": "<svg>"}) == {**brand.DEFAULT, "name": "Leaf"}
