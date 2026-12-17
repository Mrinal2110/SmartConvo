"""Plan contract and privacy rules for /v1/interpret (DORE 0.9.3, lab)."""
import pytest
from fastapi.testclient import TestClient

from smartcloud.app import app, light


@pytest.fixture(autouse=True)
def _no_rate_limit():
    app.dependency_overrides[light] = lambda: None
    yield
    app.dependency_overrides.pop(light, None)
from smartcloud.interpret import interpret, OPERATIONS, OPERATORS, CHECKS

H = {"X-SC-Consent": "question"}
BODY = {"schema_version": 1, "app_version": "0.9.3", "question": ""}

# (question, operation, {(field, operator)}, logic)  newly written; not from the sealed 500
CASES = [
    ("Which employees earned more than [AMOUNT_1] but received no incentives?", "FILTER", {("salary", "GT"), ("incentive", "ABSENT")}, "AND"),
    ("How many students in section A scored above [NUM_1] in maths?", "COUNT", {("maths", "GT"), ("section", "EQ")}, "AND"),
    ("Which products cost less than [AMOUNT_1] or more than [AMOUNT_2]?", "FILTER", {("price", "LT"), ("price", "GT")}, "OR"),
    ("Students with attendance between [PERCENT_1] and [PERCENT_2]", "FILTER", {("attendance", "BETWEEN")}, "AND"),
    ("employees with [NUM_1] or more years of experience", "FILTER", {("experience", "GTE")}, "AND"),
    ("items priced at [AMOUNT_1] or less", "FILTER", {("price", "LTE")}, "AND"),
    ("What is the average salary of the sales team?", "AVG", set(), "AND"),
    ("What is the total rent paid this year?", "SUM", set(), "AND"),
    ("Who has the highest balance?", "MAX", set(), "AND"),
    ("Which item is the cheapest?", "MIN", set(), "AND"),
    ("How much more did [NAME_1] earn than [NAME_2]?", "DIFFERENCE", set(), "AND"),
    ("What percentage of students passed?", "PERCENTAGE", set(), "AND"),
    ("What is the remaining balance on the loan?", "REMAINING", set(), "AND"),
    ("How long is the warranty?", "DURATION", set(), "AND"),
    ("Compare the old and new leave policy", "COMPARE", set(), "AND"),
    ("What are the steps to renew the licence?", "SEQUENCE", set(), "AND"),
    ("List all suppliers except [NAME_1]", "LIST", set(), "AND"),
    ("how many marks did [NAME_1] get", "LOOKUP", set(), "AND"),
    ("Explain that in simple words", "SIMPLIFY", set(), "AND"),
    ("Tell me more about that", "ELABORATE", set(), "AND"),
    ("Summarise it in [WORDS_1] words", "SHORTEN", set(), "AND"),
    ("How many invoices are there?", "COUNT", set(), "AND"),
    ("What is the primary figure minus the secondary figure?", "DIFFERENCE", set(), "AND"),
    ("If the first figure is doubled, what is the result?", "SCALE", set(), "AND"),
    ("Is the first figure greater than the second figure?", "COMPARE", set(), "AND"),
    ("Which is larger, the first or second figure?", "COMPARE", set(), "AND"),
    ("Who is the account holder?", "LOOKUP", set(), "AND"),
    ("What does premium mean?", "DEFINE", set(), "AND"),
]


@pytest.mark.parametrize("q,op,conds,logic", CASES)
def test_plan(q, op, conds, logic):
    p = interpret(q)
    assert p["operation"] == op
    assert {(c["field"], c["operator"]) for c in p["conditions"]} == conds
    if conds:
        assert p["logic"] == logic


def test_exclusions_and_checks():
    p = interpret("List all suppliers except [NAME_1] and [NAME_2]")
    assert p["exclusions"] == ["[NAME_1]", "[NAME_2]"]
    assert {"EXCLUSION", "SUBJECT_MATCH", "COMPLETENESS"} <= set(p["required_checks"])


def test_two_part_question():
    p = interpret("What is the total rent and when is it due?")
    assert len(p["answer_parts"]) == 2


def test_plan_uses_only_known_vocabulary():
    for q, *_ in CASES:
        p = interpret(q)
        assert p["operation"] in OPERATIONS
        assert all(c["operator"] in OPERATORS for c in p["conditions"])
        assert set(p["required_checks"]) <= set(CHECKS)


def test_unsupported_operation_degrades_to_search():
    p = interpret("What percentage of students passed?", ["SEARCH", "LOOKUP"])
    assert p["operation"] == "SEARCH" and p["unsupported"] == ["PERCENTAGE"]


@pytest.mark.parametrize("q", [
    "email a@b.com the salary", "call +91 98765 43210", "salary above 50000", "salary above 50,000",
    "invoice INV-2027-42 total", "pan ABCDE1234F", "see https://x.y/z", "salary above 1,25,000",
])
def test_unredacted_values_are_refused(q):
    c = TestClient(app)
    r = c.post("/v1/interpret", json={**BODY, "question": q}, headers=H)
    assert r.status_code == 422


def test_route_requires_question_consent():
    c = TestClient(app)
    r = c.post("/v1/interpret", json={**BODY, "question": "what is the total"})
    assert r.status_code == 403


def test_route_returns_plan():
    c = TestClient(app)
    r = c.post("/v1/interpret", json={**BODY, "question": "Which employees earned more than [AMOUNT_1]?"}, headers=H)
    assert r.status_code == 200
    body = r.json()
    assert body["schema_version"] == 1 and body["operation"] == "FILTER" and len(body["plan_id"]) == 16
    assert "[AMOUNT_1]" in str(body["conditions"])


def test_response_never_echoes_document_or_code():
    p = interpret("Which employees earned more than [AMOUNT_1]?")
    text = str(p).lower()
    for bad in ("select ", "eval(", "exec(", "import ", "<script"):
        assert bad not in text
