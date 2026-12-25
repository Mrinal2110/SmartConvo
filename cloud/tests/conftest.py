import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))

import pytest


@pytest.fixture(scope="module", autouse=True)
def everybody_agreed(request):
    """The accounts these tests make are adults who agreed to the terms. test_us_rules.py is about those who didn't yet."""
    if request.module.__name__ == "test_us_rules":
        yield
        return
    from smartcloud.communities import agree
    with pytest.MonkeyPatch.context() as m:
        m.setattr(agree, "allowed", lambda uid: True)
        yield
