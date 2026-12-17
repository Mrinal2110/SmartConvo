import os
import sys
from pathlib import Path

os.environ.setdefault("SC_SIGNAL_DB", ":memory:")
sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
