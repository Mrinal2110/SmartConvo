from pathlib import Path

from smartcloud.communities import hashtags as H
from smartcloud.communities import rules

ENGINE = Path(__file__).parents[2] / "engine/src/main/resources"


def test_the_app_has_the_same_lists():
    for name in ("hashtags.txt", "hashtags-more.txt", "hashtags-dark.txt", "hashtags-same.txt", "hashtags-plain.txt", "hashtags-parents.txt", "hashtags-cues.txt", "hashtags-code.txt"):
        assert (ENGINE / name).read_bytes() == Path(H.__file__).with_name(name).read_bytes()


def test_the_longer_and_the_dark_list_have_no_repeats_and_fold_like_search_keywords():
    short, more, dark = ([t for _, tags in g for t in tags] for g in (H.groups(), H.more(), H.dark()))
    assert 950 <= len(short + more) <= 1100 and 300 <= len(dark) <= 400
    every = short + more + dark
    assert len({" ".join(H._words(t)) for t in every}) == len(every)
    for t in every:
        assert rules.keyword_list(t) == [t]


def test_the_dark_list_is_never_suggested():
    for _, tags in H.dark():
        for t in tags:
            assert t not in H.pick(t, t, [])


def test_nobody_makes_a_deep_dark_hashtag_while_it_is_off(monkeypatch):
    for _, tags in [g for g in H.dark() if g[0].startswith("[deep dark]")]:
        for t in tags:
            assert H.off_limits(t) and H.off_limits(t.replace(" ", "")) and H.own([t]) == []
    assert H.off_limits("serial killer")
    for t in ("mystery", "ghost stories", "heartbreak", "warli", "star wars", "tara comics"):
        assert not H.off_limits(t)
    monkeypatch.setattr(H, "DARK", True)
    assert not H.off_limits("murder")


def test_the_longer_list_counts_when_the_file_is_about_it():
    assert "cricket" in H.pick("Cricket scorebook", "", [])
    assert "cricket" in H.pick("Letter", "", [{"text": "cricket " * 9}])
    assert "cricket" not in H.pick("Letter", "", [{"text": "cricket " * 4 + "We met on Sunday. " * 40}])
    assert "cricket" not in H.pick("Letter", "", [{"text": "cricket " * 6 + "We met on Sunday. " * 400}])
    assert H.own(["#MughalEmpire"]) == ["mughal empire"]


def test_a_hashtag_brings_the_broader_one():
    assert H.pick("Kabaddi rules", "", []) == ["kabaddi", "sports"]
    assert "sports" not in H.pick("Kabaddi rules", "", [], hidden={"sports"})
    short = H.short()
    groups = {g for g, _ in H.more()}
    assert all(g in groups for g in H._tree()[1])
    every = short | {t for _, tags in H.more() for t in tags}
    assert all(t in every and p in every for t, p in H._tree()[0].items() if p != "none") and all(p in every for p in H._tree()[1].values())


def test_a_web_address_in_a_file_is_not_its_subject():
    assert H.pick("Letter", "", [{"text": "See https://a.example/one.html and two.html. " * 9}]) == ["letters"]


def test_the_list_is_short_and_folded_like_search_keywords():
    tags = [t for _, group in H.groups() for t in group]
    assert 30 <= len(tags) <= 50 and len(tags) == len(set(tags))
    for t in tags:
        assert rules.keyword_list(t) == [t]


def test_hashtags_are_the_lists_own_or_typed():
    assert H.own(["#StudyNotes", "study-notes", "Poem", "#RandomThing", "random thing", "#", "mini_tools"]) == ["study notes", "poems", "random thing", "mini tools"]
    assert H.own(["#", "a", "2026", "one two three four", "a word far too long to be one", "dore official", "नमस्ते"]) == []
    assert H.own(["#RandomThing"], hidden={"random thing"}) == []
    assert H.own(["#Art"], hidden={"art"}) == []
    assert len(H.own([t for _, group in H.groups() for t in group])) == H.MAX_ON_POST


def test_picks_from_the_title_and_description():
    assert H.pick("The Lake House", "A short story about two brothers", [])[0] == "stories"
    assert "maths" in H.pick("Algebra revision", "", [])
    assert "stories" not in H.pick("The Lake House", "A short story", [], hidden={"stories"})


def test_a_word_in_the_file_counts_from_three_uses():
    assert H.pick("Untitled", "", [{"text": "We walked to the school and went home."}]) == []
    assert H.pick("Untitled", "", [{"text": "The crop was good. The farmer sold the crop. Irrigation helped."}]) == ["farming"]


def test_confirmed_hashtags_win_over_picks():
    post = {"title": "Algebra revision", "own_hashtags": ["guides"]}
    assert H.of_post(post, []) == ["guides"]
    assert "maths" in H.of_post({"title": "Algebra revision"}, [])


def test_a_persons_own_hashtag_comes_first_beside_the_list():
    post = {"title": "Algebra revision", "own_hashtags": ["guides"], "my_hashtag": "ravi comics"}
    assert H.of_post(post, []) == ["ravi comics", "guides"]
    assert H.of_post(post, [], hidden={"ravi comics"}) == ["guides"]
    assert "maths" in H.of_post({"title": "Algebra revision", "my_hashtag": "ravi comics"}, [])


def test_a_hashtag_never_matches_a_post_that_only_says_the_word():
    assert H.search_words(["history", "photosynthesis"], ["science"]) == ["photosynthesis", "science"]
    assert H.search_words(["history"], ["history"]) == ["history"]


def test_handle_from_name():
    assert rules.handle_from_name("Green Valley School", "ab12c") == "green_valley_school_ab12c"
    assert rules.HANDLE.match(rules.handle_from_name("Kendriya Vidyalaya No. 2, Hyderabad Begumpet", "ab12c"))
    assert rules.handle_from_name("!!", "ab12c") == "community_ab12c"
    assert rules.handle_from_name("Dore fans", "ab12c").startswith("c_")


def test_words_that_mean_a_hashtag_give_it():
    every = {t for groups in (H.groups(), H.more(), H.dark()) for _, tags in groups for t in tags}
    lone = {" ".join(H._words(t)) for t in every}
    for other, tag in H.same().items():
        assert tag in every and " ".join(H._words(other)) not in lone, other
    assert H.own(["#Tech", "technical", "technologies", "Technology"]) == ["technology"]
    assert H.own(["studynotes", "e-commerce", "random thing"]) == ["study notes", "e commerce", "random thing"]
    assert H.asked(["tech", "technology", "ball"]) == {"technology": ["tech", "technology"], "ball": ["ball"]}


def examples():
    text = (Path(__file__).parents[2] / "testdata/hashtags-examples.txt").read_text(encoding="utf-8")
    for one in text.split("\n=== ")[1:]:
        head, _, content = one.partition("\n")
        yield [x.strip() for x in head.split("|")], content


def test_the_app_and_the_panel_pick_the_same():
    for (kind, title, about, want), content in examples():
        text = rules.said_in_code(content, kind) if kind in H.CODE else content
        assert ", ".join(H.for_new(title, about, text, kind)) == want, title


def test_a_word_an_admin_added_is_picked_and_the_rest_waits():
    text = "Bees at work\nThe bees came back in the evening, all of them. The kettle was on, and the kettle sang."
    assert H.for_new("", "", text) == []
    assert H.for_new("", "", text, added={"bees": "Farming and nature"}) == ["bees", "farming"]
    assert H.for_new("Cricket", "", "", hidden={"cricket"}) == ["sports"]
    assert "bees" in H.outside(text) and "kettle" in H.outside(text)
    assert "bees" not in H.outside(text, {"bees": "Farming and nature"})
    assert H.own(["#Bee"], added={"bees": "Farming and nature"}) == ["bees"]


def test_words_that_mean_a_hashtag_in_code_count_in_code_only():
    names = {t for groups in (H.groups(), H.more()) for _, tags in groups for t in tags}
    assert H._in_code() and set(H._in_code()) <= names
    assert "productivity" in H.for_new("", "", "Pomodoro\nStart and take a break", "html")
    for kind in ("article", "pdf", "docx", "txt", ""):
        assert H.for_new("", "", "Pomodoro\nStart and take a break", kind) == []


def test_the_scripts_a_page_brings_along_are_read_and_its_libraries_are_not():
    import base64
    def pin(**files):
        return "<h1>Play</h1>\n<script type=\"application/x-folenzo-files\">\n" + "".join(
            f"{n.replace('__', '%2F').replace('_', '.')} {base64.b64encode(t.encode()).decode()}\n" for n, t in files.items()) + "</script>\n"
    said = rules.said_in_code(pin(game_js="show('Mars has two moons'); let marsColour = '#ff0000'", three_min_js="say('Not about it')",
                                  lib__x_js="say('Not this either')", look_css="/* Nor is this */"), "html")
    assert "Mars has two moons" in said and "marsColour" not in said and "ff0000" not in said
    assert "Not about it" not in said and "either" not in said and "Nor is this" not in said
    assert "Play" in rules.said_in_code(pin() + "broken", "html")
    assert "Play" in rules.said_in_code("<h1>Play</h1>\n<script type=\"application/x-folenzo-files\">\na.js %%%\n</script>\n", "html")
