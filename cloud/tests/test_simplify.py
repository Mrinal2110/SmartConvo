from smartcloud.simplify import sentences, simplify


def _parts(text):
    return [(p["relation"], p["text"]) for p in simplify(text)[0]["parts"]]


def test_sentence_split_keeps_abbreviations():
    assert sentences("Pay Rs. 500 to Mr. A. Rao. Then sign.") == ["Pay Rs. 500 to Mr. A. Rao.", "Then sign."]


def test_exception_split():
    assert _parts("Treatment is excluded for the first 30 days, except for accidental injuries.") == [
        ("main", "Treatment is excluded for the first 30 days."), ("exception", "Except for accidental injuries.")]


def test_leading_condition():
    assert _parts("If the tenant pays rent after the 5th, a late fee of Rs. 500 applies.") == [
        ("main", "A late fee of Rs. 500 applies."), ("condition", "If the tenant pays rent after the 5th.")]


def test_relative_clause():
    assert _parts("The deposit, which is refundable, must be paid on signing.") == [
        ("main", "The deposit must be paid on signing."), ("detail", "The deposit is refundable.")]


def test_negation_kept():
    parts = _parts("Although the jars look sturdy, they must not go in the dishwasher.")
    assert ("main", "They must not go in the dishwasher.") in parts


def test_simple_sentence_untouched():
    out = simplify("Mr. Rao signed on 1 March 2027.")[0]
    assert out["split"] is False and out["parts"][0]["text"] == "Mr. Rao signed on 1 March 2027."
