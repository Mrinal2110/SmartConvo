#!/usr/bin/env bash
# Document check: imports every PDF/DOCX/TXT in a private folder through the engine (layout reader, tables,
# answers), asks the questions in that folder's questions.tsv, and writes check-report.md there.
# Real documents stay in that folder; nothing is copied into the repository.
#
#   scripts/doc-check.sh /path/to/folder
#
# questions.tsv format (tab-separated):
#   == Name @ file.pdf
#   kind<TAB>question<TAB>expected text ("a&&b" = all, "a||b" = any)
set -euo pipefail
dir="$(cd "${1:?folder with documents and questions.tsv}" && pwd)"
[ -f "$dir/questions.tsv" ] || { echo "missing $dir/questions.tsv"; exit 1; }
cd "$(dirname "$0")/.."
./gradlew -q :engine:test --rerun --tests '*RealDocumentsTest*' -Psmartconvo.realdocs="$dir" >/dev/null 2>&1 || true
if [ -f "$dir/check-report.md" ]; then
  grep -m1 "Questions:" "$dir/check-report.md"
  echo "Report: $dir/check-report.md (blocks and tables: $dir/*.blocks.txt, *.tables.txt)"
else
  echo "No report written; run ./gradlew :engine:test --tests '*RealDocumentsTest*' -Psmartconvo.realdocs=$dir to see errors"; exit 1
fi
