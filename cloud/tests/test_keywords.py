from smartcloud.communities import rules


def test_post_keywords_title_text_and_phrases():
    blocks = [{"text": "Street food stalls open at 6 pm. Street food prices are fixed by the market committee."},
              {"text": "The market committee meets on Monday."}]
    k = rules.post_keywords("Pune Street Food Guide", "Where to eat near the station", blocks)
    for w in ("pune", "street", "food", "street food", "guide", "eat", "station", "market", "committee",
              "market committee"):
        assert w in k, w
    for w in ("the", "at", "are", "6"):
        assert w not in k, w
    assert len(k) <= rules.MAX_KEYWORDS


def test_keyword_list_folds_like_posts():
    assert rules.keyword_list("Café, STREET  food,,café,new-york") == ["cafe", "street food", "new york"]
    assert len(rules.keyword_list(",".join(f"k{i}" for i in range(50)))) == 30
