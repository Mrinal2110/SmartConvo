from smartcloud.expand import expand
from smartcloud.research import Block, research

BOOK = [
    Block("b1", "Chapter 9: Force and Laws of Motion", kind="heading"),
    Block("b2", "Inertia is the tendency of a body to stay at rest or keep moving. Newton's first law describes inertia."),
    Block("b3", "When a moving bus brakes, passengers lean forward because of the inertia of motion."),
    Block("b4", "Photosynthesis happens in green leaves."),
    Block("b5", "Rent payable by the lessee | Rs 12,000 | per month", kind="table_row"),
]


def test_concept_from_pack():
    v = expand("Why do we go forward when the bus suddenly stops?")
    assert v[0].strategy == "concept:inertia"


def test_spelling_names_the_fix():
    strategies = [v.strategy for v in expand("amount payable by tennant")]
    assert "spelling:tennant->tenant" in strategies


def test_synonym_whole_words_only():
    # "rent" is in a synonym group; "parent" must not be rewritten.
    assert all("parental" not in v.query for v in expand("is my parent covered"))


def test_research_finds_inertia_passage():
    hits = research("Why do we go forward when the bus suddenly stops?", BOOK, top_k=3)
    assert {h.block_id for h in hits[:2]} == {"b2", "b3"}
    assert hits[0].neighbours


def test_research_uses_synonyms():
    hits = research("how much does the tenant pay", BOOK, top_k=1)
    assert hits[0].block_id == "b5"
    assert hits[0].strategy.startswith("synonym:tenant")
