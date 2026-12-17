"""Question interpretation for DORE 0.9.3: a redacted question in, a structured plan out.

The phone redacts values first ([AMOUNT_1], [NAME_1], [DATE_1], [NUM_1], ...), keeps the mapping, and
runs the plan against its own documents. This module never sees document content, never returns code
or SQL, and only plans operations the phone says it supports.

Rules only: no model runs here. In the lab, MiniLM intent matching changed the plan for 17 of 1,000
questions, which did not justify a model server; it is parked for local testing.
"""

import hashlib
import re
from collections import OrderedDict
from dataclasses import asdict, dataclass, field
from functools import lru_cache

from .expand import _pack, expand
from .text import normalize

SCHEMA_VERSION = 1

OPERATIONS = (
    "SCALE", "SEARCH", "LOOKUP", "LIST", "FILTER", "COUNT", "SUM", "AVG", "MIN", "MAX", "TOP", "GROUP", "ORDER",
    "COMPARE", "DIFFERENCE", "PERCENTAGE", "RATIO", "REMAINING", "DURATION", "SEQUENCE", "DEFINE",
    "ELABORATE", "SIMPLIFY", "SHORTEN", "CONTINUE",
)
OPERATORS = ("EQ", "NE", "GT", "GTE", "LT", "LTE", "BETWEEN", "ABSENT", "CONTAINS")
CHECKS = ("SCOPE", "COLUMN_MATCH", "ALL_CONDITIONS", "UNIT_MATCH", "SUBJECT_MATCH", "EXCLUSION",
          "COMPLETENESS", "CONTRADICTION")

PLACEHOLDER = re.compile(r"\[(AMOUNT|NUM|DATE|NAME|ID|PERCENT|WORDS)_\d{1,2}\]")
_LEAK = [
    re.compile(r"\b[\w.+-]+@[\w-]+\.[\w.-]+\b"),                 # email
    re.compile(r"\bhttps?://|\bwww\.", re.I),                    # link
    re.compile(r"\+?\d[\d\s-]{7,}\d"),                           # phone
    re.compile(r"\d{4,}|\d{1,3}(?:,\d{2,3})+"),                  # amounts, years, ids
    re.compile(r"\b(?=[A-Za-z]*\d)(?=\w*[A-Za-z])[A-Za-z0-9-]{5,}\b"),  # INV-2027, ABCDE1234F
]


class NotRedacted(ValueError):
    """The question still holds something the phone should have replaced."""


def check_redacted(question: str) -> None:
    bare = PLACEHOLDER.sub(" ", question)
    for rx in _LEAK:
        if rx.search(bare):
            raise NotRedacted(rx.pattern)


@dataclass
class Condition:
    field: str
    operator: str
    value: str | int | None = None
    value2: str | None = None


@dataclass
class Plan:
    schema_version: int
    plan_id: str
    intent: str
    operation: str
    entity: str | None
    conditions: list[Condition]
    logic: str
    exclusions: list[str]
    measure: str | None
    return_fields: list[str]
    answer_parts: list[str]
    aliases: dict[str, list[str]]
    search_terms: list[str]
    required_checks: list[str]
    word_limit: str | None
    source: str
    confidence: float
    unsupported: list[str] = field(default_factory=list)

    def as_dict(self) -> dict:
        return asdict(self)


# ---------- rules ----------

_CONVERSATION = [
    ("ELABORATE", r"\b(elaborate|tell me more|more detail|explain (it|that|this) (more|further)|expand on|go deeper)\b"),
    ("SIMPLIFY", r"\b(simplify|simpler|simple (words|terms|language)|like i'?m (five|5|a child)|layman|easy words)\b"),
    ("SHORTEN", r"\b(shorten|shorter|briefly|in brief|summari[sz]e (it|that|this|the answer)|tl;?dr|in (\[WORDS_\d+\]|\[NUM_\d+\]|one|two|three|a few) (words|lines|sentences?))\b"),
    ("CONTINUE", r"^(and|what about|how about|continue|go on|next)\b"),
]
_OPS = [  # order matters: first match wins
    ("PERCENTAGE", r"\b(percent(age)?|what %|share of)\b"),
    ("RATIO", r"\bratio\b"),
    ("SCALE", r"\b(doubled|tripled|halved|times|multiplied by|divided by)\b"),
    ("DIFFERENCE", r"\b(minus|subtract(ed)?|difference (in|of)|how much (more|less|higher|lower)|how many more|how many fewer|gap between)\b"),
    ("REMAINING", r"\b(remaining|left over|how much (is )?left|balance (due|left|remaining)|still (owed|due|pending))\b"),
    ("DURATION", r"\b(how long|duration|how many (days|weeks|months|years) (between|from|until|since))\b"),
    ("COMPARE", r"^(is|are|was|were|does|did) .*\b(greater|larger|more|less|smaller|higher|lower|bigger|longer|shorter|earlier|later) than\b|\bwhich is (larger|bigger|smaller|higher|lower|greater|more|less|longer|shorter|earlier|later)\b"),
    ("AVG", r"\b(average|avg)\b|\bmean\b(?! ?\??$)"),
    ("SUM", r"\b(total|sum|altogether|in all|combined|overall amount)\b"),
    ("TOP", r"\btop \[(NUM)_\d+\]|\btop (three|five|ten|\d)\b"),
    ("MAX", r"\b(highest|maximum|max|most|largest|biggest|greatest|top|best|longest|oldest)\b"),
    ("MIN", r"\b(lowest|minimum|min|least|smallest|fewest|cheapest|worst|shortest|youngest)\b"),
    ("COMPARE", r"\b(compare|comparison|versus|vs\.?|differ(ence)? between|better|which is (more|less))\b"),
    ("GROUP", r"\b(by each|per (department|section|class|category|month|team)|group(ed)? by|for each)\b"),
    ("ORDER", r"\b(sort(ed)?|rank(ed)?|in order|ascending|descending|arrange)\b"),
    ("LIST", r"^(list|name|show|give me) (all|every|the)?|\bwhat are (all )?the (\w+ )?(items|documents|members|names|requirements)\b"),
    ("SEQUENCE", r"\b(steps?|procedure|process|how (do|can|should) (i|we|you)|how to)\b"),
    ("DEFINE", r"^(what is an? \w+$|what does .* mean|define|meaning of|explain (what|the term))\b"),
]
_MEASURE_AFTER_HOW_MANY = r"how many (marks|points|rupees|dollars|hours|days|weeks|months|years|units|kg|km|litres|liters|credits|leaves?)"
_CMP = [
    ("BETWEEN", r"between (?P<v>\[\w+_\d+\]) and (?P<v2>\[\w+_\d+\])"),
    ("GTE", r"(at least|no less than|minimum of|not less than)\s+(?P<v>\[\w+_\d+\])"),
    ("GTE", r"(?P<v>\[\w+_\d+\])\s+(or more|and above|or above|plus)\b(?!\s+than)"),
    ("LTE", r"(at most|no more than|maximum of|not more than|up to)\s+(?P<v>\[\w+_\d+\])"),
    ("LTE", r"(?P<v>\[\w+_\d+\])\s+(or less|and below|or below)\b(?!\s+than)"),
    ("GT", r"(more than|greater than|higher than|over|above|exceed(s|ing|ed)?|bigger than)\s+(?P<v>\[\w+_\d+\])"),
    ("LT", r"(less than|lower than|fewer than|under|below|smaller than)\s+(?P<v>\[\w+_\d+\])"),
    ("EQ", r"(equal to|exactly|=)\s+(?P<v>\[\w+_\d+\])"),
]
_FIELD_BEFORE = re.compile(r"(?:with|whose|having|where|who|that|which)?\s*(?:a|an|the)?\s*((?:\w+\s){0,2}?\w+)(?:\s+(?:is|are|was|were|of|scored?|earn(?:s|ed)?|got|gets|has|have|had|costs?|paid|received|spent|made))?\s*$")
_NEGATIVE = re.compile(r"\b(?:no|without|zero|did not (?:get|receive|have|pay|take)|didn'?t (?:get|receive|have|pay|take)|not (?:received|paid|taken|given)|never (?:received|got|paid))\s+(?:any\s+)?(\w+(?:\s\w+)?)")
_CODE = re.compile(r"\b(section|class|grade|division|group|team|department|dept|batch|shift|block|ward|zone)\s+([a-z]|\[\w+_\d+\])(?=\s|$|\?|,)")
_EXCLUDE = re.compile(r"\b(?:except(?: for)?|excluding|other than|apart from|besides|not counting|leaving out)\s+((?:\[\w+_\d+\]|\w+)(?:\s*(?:,|and|or)\s*(?:\[\w+_\d+\]|\w+))*)")
_VERB_FIELD = {"earn": "salary", "earned": "salary", "earns": "salary", "paid": "salary", "scored": "marks",
               "score": "marks", "scores": "marks", "got": None, "cost": "price", "costs": "price", "spent": "amount", "priced": "price", "aged": "age", "weighs": "weight"}
_ENTITY = re.compile(r"\b(?:which|what|list(?: all)?(?: the)?|show(?: all)?(?: the)?|how many|all)\s+(\w+?)s?\b")
_PREP = {"with", "for", "in", "of", "to", "by", "at", "on", "and", "or", "but", "than", "the", "who", "that", "which"}
_STOP_ENTITY = {"is", "are", "was", "were", "do", "does", "did", "the", "of", "much", "many", "one", "time", "day"}


def _concept_field(word: str) -> str:
    w = normalize(word).strip()
    if w in _VERB_FIELD and _VERB_FIELD[w]:
        return _VERB_FIELD[w]
    for c in _pack().concepts:
        names = [normalize(x) for x in c.get("words", []) + [c.get("name", "")]]
        if w in names and c.get("name"):
            return normalize(c["name"])
    return w


def _conditions(q: str) -> tuple[list[Condition], str]:
    conds: list[Condition] = []
    for op, rx in _CMP:
        for m in re.finditer(rx, q):
            before = q[: m.start()].rstrip()
            fm = _FIELD_BEFORE.search(before)
            words = before.split()[-3:]
            verb = next((w for w in reversed(words) if _VERB_FIELD.get(w)), None)
            after = re.match(r"\s*in (\w+)", q[m.end():])
            if after and after.group(1) not in ("total", "all", "the", "a"):
                fld = _concept_field(after.group(1))
            elif verb:
                fld = _VERB_FIELD[verb]
            else:
                fw = fm.group(1).split() if fm else []
                fld = _concept_field(fw[-1]) if fw else "value"
            if fld in _STOP_ENTITY | _PREP or fld.startswith("[") or len(fld) < 2:
                nxt = re.match(r"\s*(?:(?:years?|months?|days?|hours?|units?)\s+)?(?:of\s+)?([a-z]{3,})", q[m.end():])
                fld = _concept_field(nxt.group(1)) if nxt and nxt.group(1) not in _PREP else "value"
            conds.append(Condition(fld, op, m.groupdict().get("v"), m.groupdict().get("v2")))
        q = re.sub(rx, " ", q)  # a span is used by one comparator only
    named = {c.field for c in conds if c.field != "value"}
    if len(named) == 1:
        for c in conds:
            if c.field == "value":
                c.field = next(iter(named))
    for m in _CODE.finditer(q):
        conds.append(Condition(m.group(1), "EQ", m.group(2).upper() if m.group(2).startswith("[") else m.group(2)))
    for m in _NEGATIVE.finditer(q):
        fld = _concept_field(m.group(1).split()[-1].rstrip("s"))
        conds.append(Condition(fld, "ABSENT", 0))
    logic = "OR" if conds and re.search(r"\b(either|or)\b", q) and not re.search(r"\band\b|\bbut\b", q) else "AND"
    return conds, logic


def _parts(q: str) -> list[str]:
    parts = re.split(r"\?\s*(?=\w)|\b(?:and also|as well as|and then|also)\b|,?\s+and\s+(?=(?:what|who|when|where|which|how|is|are|does|do)\b)", q)
    return [p.strip(" ?,.") for p in parts if p and len(p.strip(" ?,.").split()) >= 2]


def _rule_operation(q: str) -> tuple[str | None, str | None, str | None]:
    """(operation, conversation intent, measure)."""
    for intent, rx in _CONVERSATION:
        if re.search(rx, q):
            return intent, intent, None
    measure = None
    m = re.search(_MEASURE_AFTER_HOW_MANY, q)
    if m:
        measure = m.group(1)
    for op, rx in _OPS:
        if re.search(rx, q):
            return op, None, measure
    if re.search(r"\bhow many\b", q) and not measure:
        return "COUNT", None, None
    return None, None, measure


# ---------- plan ----------

_cache: "OrderedDict[str, dict]" = OrderedDict()
CACHE_SIZE = 2048


def interpret(question: str, supported: list[str] | None = None) -> dict:
    check_redacted(question)
    q = " ".join(question.lower().split())[:300]
    q = PLACEHOLDER.sub(lambda m: m.group(0).upper(), re.sub(r"\[(\w+_\d+)\]", lambda m: "[" + m.group(1).upper() + "]", q))
    key = hashlib.sha256((q + "|" + ",".join(sorted(supported or []))).encode()).hexdigest()
    if key in _cache:
        _cache.move_to_end(key)
        return _cache[key]

    op, conv, measure = _rule_operation(q)
    conds, logic = _conditions(q)
    excl = []
    for m in _EXCLUDE.finditer(q):
        excl += [x.strip() for x in re.split(r",|\band\b|\bor\b", m.group(1)) if x.strip()]
    if conds and op in (None, "LOOKUP", "DEFINE", "LIST"):
        op = "FILTER"
    if op is None and (measure or re.match(r"(who|what|which|when|where|whose|is|are|does|do|did|has|have)\b", q)):
        op = "LOOKUP"
    source, conf = "rules", 0.9 if op else 0.3
    if op is None:
        op = "SEARCH"
    intent = conv or ("CALCULATE" if op in ("SUM", "AVG", "DIFFERENCE", "PERCENTAGE", "RATIO", "REMAINING", "DURATION")
                      else "FILTER" if op in ("FILTER", "COUNT") and conds else op)

    em = _ENTITY.search(q)
    entity = em.group(1) if em and em.group(1) not in _STOP_ENTITY and not em.group(1).startswith("[") else None
    if entity and measure and entity == measure:
        entity = None
    return_fields = [f"{entity}_name"] if entity and op in ("FILTER", "LIST", "MAX", "MIN", "TOP") else []
    if measure:
        return_fields.append(measure)

    pack = _pack()
    aliases = {}
    for f in {c.field for c in conds} | ({measure} if measure else set()):
        group = next((sorted(g - {f}) for g in pack.groups if f in g), [])
        concept = next((c.get("words", []) for c in pack.concepts if normalize(c.get("name", "")) == f), [])
        al = sorted(set(group + [normalize(w) for w in concept]) - {f})[:8]
        if al:
            aliases[f] = al

    checks = ["SCOPE"]
    if conds:
        checks += ["COLUMN_MATCH"] + (["ALL_CONDITIONS"] if len(conds) > 1 else [])
    if re.search(r"\[(AMOUNT|PERCENT)_", q) or op in ("SUM", "AVG", "DIFFERENCE", "RATIO", "REMAINING"):
        checks.append("UNIT_MATCH")
    if "[NAME_" in q:
        checks.append("SUBJECT_MATCH")
    if excl:
        checks.append("EXCLUSION")
    if op in ("LIST", "SEQUENCE", "FILTER"):
        checks.append("COMPLETENESS")

    unsupported = []
    if supported is not None and op not in supported:
        unsupported.append(op)
        op = "SEARCH" if "SEARCH" in supported else op
    for c in conds:
        if supported is not None and c.operator not in OPERATORS:
            unsupported.append(c.operator)

    wl = re.search(r"in (\[(?:words|num)_\d+\]) (?:words|lines|sentences)", q)
    variants = [v.query for v in expand(PLACEHOLDER.sub(" ", question))][:5] if not conv else []
    plan = Plan(SCHEMA_VERSION, key[:16], intent, op, entity, conds, logic, excl, measure, return_fields,
                _parts(q) if not conv else [], aliases, variants, checks,
                wl.group(1).upper() if wl else None, source, conf, unsupported)
    out = plan.as_dict()
    _cache[key] = out
    if len(_cache) > CACHE_SIZE:
        _cache.popitem(last=False)
    return out
