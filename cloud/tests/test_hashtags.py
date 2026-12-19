from smartcloud.communities import hashtags as H
from smartcloud.communities import rules


def test_count_grows_with_pages():
    assert [H.tag_count(p) for p in (1, 10, 100, 500, 5000)] == [4, 9, 26, 57, 60]
    assert H.tag_count(0) == H.tag_count(1)


def test_pages_from_blocks_or_words():
    assert H.pages_of([{"text": "a", "page": 3}, {"text": "b", "page": 7}]) == 7
    assert H.pages_of([{"text": "word " * 900}]) == 3
    assert H.pages_of([]) == 1


STATS = ("A confidence interval gives a range for the population mean. The confidence interval uses the "
         "standard error. Students shall find the confidence interval for each sample. ") * 6 + \
        ("The null hypothesis says there is no effect. Reject the null hypothesis when the p value is small. ") * 5


def test_picks_distinctive_phrases_not_everyday_words():
    tags = H.pick("Statistics revision", "", [{"text": STATS}], pages=4)
    assert "confidence interval" in tags
    assert "null hypothesis" in tags
    for junk in ("shall", "students", "find", "reject", "use"):
        assert junk not in tags
    assert len(tags) <= H.tag_count(4)


def test_plurals_fold_and_phrases_replace_their_words():
    text = ("Confidence intervals and the confidence interval. " * 4)
    tags = H.pick("", "", [{"text": text}], pages=1)
    assert "confidence interval" in tags and "confidence intervals" not in tags
    assert "interval" not in tags and "confidence" not in tags


def test_scanner_noise_gets_no_hashtags_but_title_still_counts():
    noise = "Ssh aul sswe|-0F } Lom Of Squires UO (SSW) ig ateatiaie SSF Ssiw Sswe SsT- Se! 4R-A4U ANOVA 4ut " * 5
    assert H.pick("", "", [{"text": noise}], pages=1) == []
    assert "anova" in H.pick("ANOVA exam", "", [{"text": noise}], pages=1)


def test_names_need_capitals_and_contractions_never_count():
    text = ("Roland wasn't sure. Barov nodded. Barov said the Longsong Stronghold was ready. " * 4)
    tags = H.pick("", "", [{"text": text}], pages=2)
    assert "barov" in tags or "longsong stronghold" in tags
    assert not any("wasn" in t or "nodded" in t for t in tags)


def test_hidden_hashtags_are_never_picked():
    tags = H.pick("", "", [{"text": STATS}], pages=4, hidden={"confidence interval"})
    assert "confidence interval" not in tags


def test_hashtags_are_folded_like_search_keywords():
    for t in H.pick("Café Résumé guide", "", [{"text": STATS}], pages=4):
        assert rules.keyword_list(t) == [t]


def test_handle_from_name():
    assert rules.handle_from_name("Green Valley School", "ab12c") == "green_valley_school_ab12c"
    assert rules.HANDLE.match(rules.handle_from_name("Kendriya Vidyalaya No. 2, Hyderabad Begumpet", "ab12c"))
    assert rules.handle_from_name("!!", "ab12c") == "community_ab12c"
    assert rules.handle_from_name("Dore fans", "ab12c").startswith("c_")


def test_own_hashtags_fold_and_merge():
    from smartcloud.communities import hashtags as h
    mine = h.own(["#StreetFood", "street-food", "  #NEET ", "a b c d", "#", "Class_12 Physics", "x" * 50], hidden={"spam"})
    assert mine == ["street food", "neet", "class 12 physics"]
    assert h.own(["#Spam"], hidden={"spam"}) == []
    assert h.merge(["neet", "physics"], ["physics", "optics"]) == ["neet", "physics", "optics"]


def test_own_folds_accents_like_search():
    assert H.own(["#Café", "naïve bayes"]) == ["cafe", "naive bayes"]
