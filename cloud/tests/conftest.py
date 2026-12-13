import os
import subprocess
import sys
from pathlib import Path

import pytest

os.environ.setdefault("SC_SIGNAL_DB", ":memory:")
sys.path.insert(0, str(Path(__file__).resolve().parent.parent))


@pytest.fixture(scope="session")
def fixtures(tmp_path_factory) -> Path:
    """Made-up look-alike documents (typed lease, two-column page, scanned invoice), built at test time."""
    out = tmp_path_factory.mktemp("fx")
    subprocess.run([sys.executable, str(Path(__file__).parent / "make_fixtures.py"), str(out)], check=True)
    return out
