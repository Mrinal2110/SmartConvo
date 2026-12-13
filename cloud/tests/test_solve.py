from fastapi.testclient import TestClient

from smartcloud.app import app
from smartcloud.solve import solve


def test_linear_and_quadratic():
    assert solve("solve", "2x+3=11")["result"] == ["4"]
    assert solve("solve", "x^2-5x+6=0")["result"] == ["2", "3"]
    assert solve("solve", "1.5 * p = 4500", "p")["result"] == ["3000"]


def test_exact_decimals():
    assert solve("evaluate", "0.1+0.2")["result"] == "3/10"


def test_calculus_and_algebra():
    assert solve("differentiate", "x^3 + sin(x)")["result"] == "3*x^2 + cos(x)"
    assert solve("integrate", "2x")["result"] == "x^2"
    assert solve("factor", "x^2+5x+6")["result"] == "(x + 2)*(x + 3)"
    assert solve("simplify", "(x^2-1)/(x-1)")["result"] == "x + 1"


def test_no_real_solution():
    r = solve("solve", "x^2+1=0")
    assert r["result"] == [] and r["note"] == "no real solution"


def test_code_is_never_run():
    assert solve("solve", "__import__('os').system('id')")["ok"] is False
    assert solve("evaluate", "x.__class__")["ok"] is False


def test_route_needs_consent():
    c = TestClient(app)
    assert c.post("/v1/solve", json={"op": "solve", "expression": "x=1"}).status_code == 403
    r = c.post("/v1/solve", json={"op": "solve", "expression": "3x=12"}, headers={"X-SC-Consent": "question"})
    assert r.json()["result"] == ["4"]
