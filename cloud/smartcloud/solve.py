"""Maths the phone can't do: solve equations, simplify, factor, differentiate, integrate. Uses SymPy (BSD).

Input is parsed by our own small parser into SymPy objects. SymPy's text parser runs Python eval, and
eval must never see text from outside. Each job runs in a child process with a time limit, because
some inputs make SymPy run for a very long time.
"""

import multiprocessing as mp
import re

OPS = ("solve", "simplify", "factor", "expand", "evaluate", "differentiate", "integrate")
FUNCS = ("sqrt", "sin", "cos", "tan", "log", "ln", "exp", "abs")
MAX_LEN = 200
_TOKEN = re.compile(r"\s*(?:(\d+(?:\.\d+)?)|([A-Za-z]+)|(\*\*|[-+*/^()=,]))")


class ParseError(ValueError):
    pass


def tokenize(text: str) -> list[str]:
    text = text.replace("×", "*").replace("÷", "/").replace("−", "-")
    pos, out = 0, []
    while pos < len(text):
        m = _TOKEN.match(text, pos)
        if not m or m.end() == pos:
            if text[pos:].strip() == "":
                break
            raise ParseError(f"can't read '{text[pos:pos + 10]}'")
        out.append(next(g for g in m.groups() if g is not None))
        pos = m.end()
    return ["^" if t == "**" else t for t in out]


class Parser:
    """expr := term (('+'|'-') term)* ; term := unary (('*'|'/'|implicit) unary)* ;
    unary := '-' unary | power ; power := atom ('^' unary)? ; atom := number | name | func '(' expr ')' | '(' expr ')'"""

    def __init__(self, tokens: list[str], sp):
        self.t, self.i, self.sp = tokens, 0, sp
        self.symbols: dict[str, object] = {}

    def peek(self) -> str | None:
        return self.t[self.i] if self.i < len(self.t) else None

    def take(self, expected: str | None = None) -> str:
        tok = self.peek()
        if tok is None or (expected and tok != expected):
            raise ParseError(f"expected {expected or 'more input'}")
        self.i += 1
        return tok

    def expr(self):
        node = self.term()
        while self.peek() in ("+", "-"):
            node = node + self.term() if self.take() == "+" else node - self.term()
        return node

    def term(self):
        node = self.unary()
        while True:
            tok = self.peek()
            if tok in ("*", "/"):
                self.take()
                node = node * self.unary() if tok == "*" else node / self.unary()
            elif tok is not None and (tok == "(" or tok[0].isalnum()):
                node = node * self.unary()  # implicit: 2x, 3(x+1), x y
            else:
                return node

    def unary(self):
        if self.peek() == "-":
            self.take()
            return -self.unary()
        if self.peek() == "+":
            self.take()
            return self.unary()
        return self.power()

    def power(self):
        base = self.atom()
        if self.peek() == "^":
            self.take()
            return base ** self.unary()
        return base

    def atom(self):
        sp = self.sp
        tok = self.take()
        if tok[0].isdigit():
            return sp.Rational(tok)  # exact: 0.1 stays 1/10
        if tok == "(":
            node = self.expr()
            self.take(")")
            return node
        if tok.isalpha():
            low = tok.lower()
            if low in FUNCS and self.peek() == "(":
                self.take("(")
                arg = self.expr()
                self.take(")")
                fn = {"sqrt": sp.sqrt, "sin": sp.sin, "cos": sp.cos, "tan": sp.tan, "log": sp.log,
                      "ln": sp.log, "exp": sp.exp, "abs": sp.Abs}[low]
                return fn(arg)
            if low == "pi":
                return sp.pi
            if low == "e" and tok == "e":
                return sp.E
            if len(tok) > 12:
                raise ParseError("name too long")
            return self.symbols.setdefault(tok, sp.Symbol(tok))
        raise ParseError(f"unexpected '{tok}'")


def parse(text: str, sp):
    tokens = tokenize(text)
    if not tokens:
        raise ParseError("empty")
    parts, depth, cur = [], 0, []
    for tok in tokens:
        depth += tok == "("
        depth -= tok == ")"
        if tok == "=" and depth == 0:
            parts.append(cur)
            cur = []
        else:
            cur.append(tok)
    parts.append(cur)
    if len(parts) > 2:
        raise ParseError("more than one '='")
    nodes, symbols = [], {}
    for p in parts:
        parser = Parser(p, sp)
        parser.symbols = symbols
        nodes.append(parser.expr())
        if parser.peek() is not None:
            raise ParseError(f"unexpected '{parser.peek()}'")
    return nodes, symbols


def _show(value) -> str:
    return str(value).replace("**", "^")


def _solutions(sp, sols, x) -> dict:
    real = [s for s in sols if s.is_real is not False]
    out = {"variable": str(x), "result": [_show(s) for s in real],
           "approx": [str(sp.N(s, 10)) for s in real if s.is_number]}
    if sols and not real:
        out["note"] = "no real solution"
        out["complex"] = [_show(s) for s in sols]
    return out


def _run(op: str, text: str, var: str | None) -> dict:
    import sympy as sp
    nodes, symbols = parse(text, sp)
    x = symbols.get(var) if var else (sorted(symbols.values(), key=str)[0] if symbols else None)
    if var and x is None:
        x = sp.Symbol(var)
    if len(nodes) == 2:
        if op != "solve":
            raise ParseError("an equation can only be solved")
        if x is None:
            return {"result": str(sp.simplify(nodes[0] - nodes[1]) == 0).lower()}
        return _solutions(sp, sp.solve(sp.Eq(nodes[0], nodes[1]), x), x)
    e = nodes[0]
    if op == "solve":
        if x is None:
            raise ParseError("nothing to solve for")
        return _solutions(sp, sp.solve(e, x), x)
    if op in ("differentiate", "integrate") and x is None:
        raise ParseError("needs a variable")
    result = {"simplify": lambda: sp.simplify(e), "factor": lambda: sp.factor(e), "expand": lambda: sp.expand(e),
              "evaluate": lambda: sp.nsimplify(e) if e.is_number else sp.simplify(e),
              "differentiate": lambda: sp.diff(e, x), "integrate": lambda: sp.integrate(e, x)}[op]()
    out = {"result": _show(result)}
    if result.is_number:
        out["approx"] = str(sp.N(result, 12))
    if x is not None and op in ("differentiate", "integrate"):
        out["variable"] = str(x)
    return out


def _child(conn, op, text, var):
    try:
        conn.send({"ok": True, **_run(op, text, var)})
    except ParseError as e:
        conn.send({"ok": False, "error": str(e)})
    except Exception:
        conn.send({"ok": False, "error": "could not work this out"})


def solve(op: str, text: str, var: str | None = None, timeout_s: float = 5.0) -> dict:
    if op not in OPS:
        return {"ok": False, "error": "unknown operation"}
    if len(text) > MAX_LEN:
        return {"ok": False, "error": "too long"}
    if var is not None and not re.fullmatch(r"[A-Za-z]{1,12}", var):
        return {"ok": False, "error": "bad variable"}
    try:
        tokenize(text)
    except ParseError as e:
        return {"ok": False, "error": str(e)}
    # forkserver, not fork: the web server has threads, and forking a threaded process can deadlock.
    ctx = mp.get_context("forkserver")
    ctx.set_forkserver_preload(["sympy", "smartcloud.solve"])
    parent, child = ctx.Pipe(duplex=False)
    proc = ctx.Process(target=_child, args=(child, op, text, var), daemon=True)
    proc.start()
    child.close()
    if parent.poll(timeout_s):
        result = parent.recv()
        proc.join(1)
        return result
    proc.kill()
    proc.join(1)
    return {"ok": False, "error": "took too long"}
