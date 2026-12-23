from pathlib import Path

from smartcloud.communities import hashtags as H
from smartcloud.communities import rules

ENGINE = Path(__file__).parents[2] / "engine/src/main/resources/hashtags.txt"


def test_the_app_has_the_same_list():
    assert ENGINE.read_bytes() == (Path(H.__file__).with_name("hashtags.txt")).read_bytes()


def test_the_list_is_short_and_folded_like_search_keywords():
    tags = [t for _, group in H.groups() for t in group]
    assert 30 <= len(tags) <= 50 and len(tags) == len(set(tags))
    for t in tags:
        assert rules.keyword_list(t) == [t]


def test_only_hashtags_on_the_list_are_kept():
    assert H.own(["#StudyNotes", "study-notes", "Poem", "#RandomThing", "#", "mini_tools"]) == ["study notes", "poems", "mini tools"]
    assert H.own(["#Art"], hidden={"art"}) == []
    assert len(H.own([t for _, group in H.groups() for t in group])) == H.MAX_ON_POST


def test_picks_from_the_title_and_description():
    assert H.pick("The Lake House", "A short story about two brothers", [])[0] == "stories"
    assert "maths" in H.pick("Algebra revision", "", [])
    assert "stories" not in H.pick("The Lake House", "A short story", [], hidden={"stories"})


def test_a_word_in_the_file_counts_from_three_uses():
    assert H.pick("Letter", "", [{"text": "We walked to the school and went home."}]) == []
    assert H.pick("Letter", "", [{"text": "The crop was good. The farmer sold the crop. Irrigation helped."}]) == ["farming"]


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
