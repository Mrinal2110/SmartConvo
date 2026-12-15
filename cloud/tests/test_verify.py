from smartcloud.dates import find_dates
from smartcloud.verify import verify

POLICY = ["The insurance policy excludes treatment during the first 30 days, except for accidental injuries."]


def test_dropped_exception_is_corrected():
    v = verify("All treatments are excluded during the first 30 days.", POLICY)
    assert v.verdict == "partial"
    assert {i.kind for i in v.issues} >= {"exception", "overbroad"}
    assert "accidental injuries" in v.corrected_answer
    assert not v.corrected_answer.lower().startswith("all")


def test_answer_with_exception_is_supported():
    v = verify("Treatment is excluded in the first 30 days except for accidental injuries.", POLICY)
    assert v.verdict == "supported"


def test_wrong_number_fails():
    v = verify("Treatment is excluded during the first 45 days.", POLICY)
    assert v.verdict == "unsupported"
    assert any(i.kind == "number" for i in v.issues)


def test_flipped_negation_fails():
    v = verify("Yes, the jars can go in the dishwasher.", ["Do not put the jars in a dishwasher."])
    assert v.verdict == "unsupported"


def test_amount_formats_match():
    assert verify("The rent is Rs 12,000 per month.", ["Monthly rent: Rs. 12000 payable by the 5th."]).verdict == "supported"
    assert verify("Total is 1,00,000", ["Total amount 100000"]).verdict == "supported"


def test_dates_any_format():
    assert find_dates("due 15/01/2027, signed January 15, 2027 and 2027-01-15, 15th Jan 2027") == ["2027-01-15"] * 4
    assert verify("Due on 15/01/2027", ["Payment due date: January 15, 2027"]).verdict == "supported"
    assert verify("Due on 16/01/2027", ["Payment due date: January 15, 2027"]).verdict == "unsupported"


def test_numbers_split_over_passages():
    v = verify("Security deposit is Rs 54,000", ["Item | Amount", "Security deposit | Rs 54,000 | On signing"])
    assert v.verdict == "supported"


def test_condition_kept():
    v = verify("You get a refund.", ["You get a full refund only if the product is returned within 7 days."])
    assert v.verdict != "supported"
