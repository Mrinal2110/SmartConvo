"""Update-pack tool for the person who reviews improvements.

  python -m tools.packtool keygen                      # once; keep the private key in Secret Manager
  python -m tools.packtool propose candidates.json     # from stored signals (SC_SIGNAL_STORE)
  # open candidates.json, set "approved": true on the ones you checked
  python -m tools.packtool build candidates.json out/ 2   # needs SC_PACK_SIGNING_KEY
  python -m tools.packtool verify out/                 # needs SC_PACK_PUBLIC_KEY
"""

import json
import os
import sys
from pathlib import Path

from smartcloud import packs
from smartcloud.expand import PACK_DIR
from smartcloud.signals import open_store


def main(argv: list[str]) -> int:
    if not argv:
        print(__doc__)
        return 2
    cmd = argv[0]
    if cmd == "keygen":
        private, public = packs.new_keypair()
        print("private (secret, never commit):", private)
        print("public (app/src/main/assets/knowledge-pub.txt):", public)
    elif cmd == "propose":
        store = open_store()
        store.purge()
        result = packs.propose(store.recent())
        Path(argv[1]).write_text(json.dumps(result, indent=1, ensure_ascii=False) + "\n", "utf-8")
        print(f"{len(result['candidates'])} candidates, {len(result['unanswered'])} unanswered questions")
    elif cmd == "build":
        key = os.environ["SC_PACK_SIGNING_KEY"]
        candidates = json.loads(Path(argv[1]).read_text("utf-8"))
        out = packs.build(PACK_DIR, candidates, Path(argv[2]), int(argv[3]), key)
        print("built", out)
    elif cmd == "verify":
        manifest = packs.verify_pack(Path(argv[1]), os.environ["SC_PACK_PUBLIC_KEY"])
        print("ok, pack version", manifest["pack_version"])
    else:
        print(__doc__)
        return 2
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
