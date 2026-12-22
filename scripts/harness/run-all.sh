#!/bin/bash
# Runs every test set, saves per-question PASS/FAIL, and prints which questions flipped since the last run (the "flip check").
# Usage: scripts/harness/run-all.sh [private set dir ...]
#   Committed sets (testdata/*/questions.tsv with 5 columns) always run. Private sets (data that can't be committed,
#   see PROJECT_STATE.md) are passed as extra directories in the same 5-column format.
# Needs (no Gradle; Maven Central often refuses this machine):
#   WORK dir (default /tmp/work) with kotlinc/ (Kotlin compiler from github.com/JetBrains/kotlin/releases)
#   and pdfbox-app.jar (pdfbox-app-2.0.27.jar from archive.apache.org/dist/pdfbox/2.0.27/).
set -e
REPO="$(cd "$(dirname "$0")/../.." && pwd)"; WORK="${WORK:-/tmp/work}"; cd "$WORK"
export JAVA_OPTS="${JAVA_OPTS:--Xmx3g}"
# The word lists are packed at build time: run ./gradlew :engine:processResources once first.
[ -d "$REPO/engine/build/resources/main" ] || { echo "Run ./gradlew :engine:processResources first"; exit 1; }
S="$REPO/engine/src"
./kotlinc/bin/kotlinc -nowarn -jvm-target 17 -cp pdfbox-app.jar $(find $S/main/kotlin -name '*.kt') \
  $S/test/kotlin/app/smartconvo/engine/suite/{ConversationSuite,JvmPdfGlyphs,TesseractPdf,AnswerChecks}.kt \
  "$REPO"/scripts/harness/{Checks,Dev,Probe,Reg,PlanCheck}.kt -d engine-test.jar 2>&1 | grep -i "error" && exit 1 || true
CP="engine-test.jar:pdfbox-app.jar:kotlinc/lib/kotlin-stdlib.jar:$REPO/engine/build/resources/main"; J="java -Dstdout.encoding=UTF-8 -cp $CP"
rm -rf runs/new; mkdir -p runs/new
for d in "$REPO"/testdata/*/ "$@"; do
  [ -f "$d/questions.tsv" ] || continue
  # Only 5-column sets (id, category, file, question, expected) run here; the repo's own suite runs in Reg below.
  head -50 "$d/questions.tsv" | grep -v '^#' | awk -F'\t' 'NF==5{f=1} END{exit !f}' || continue
  n=$(basename "$d"); timeout 500 $J DevKt "$d" 2>/dev/null > "runs/new/$n.full" || echo "!! $n did not finish (time limit or crash): its scores below are incomplete"
  grep -E "^(PASS|FAIL)" "runs/new/$n.full" | sed 's/ | want.*//' > "runs/new/$n.txt"
  grep -m1 '^DEV' "runs/new/$n.full" | awk '{print $4}' > "runs/new/$n.cw"
done
$J RegKt "$REPO/testdata" runs/new/reg.full >/dev/null 2>&1; cut -d'|' -f1-3 runs/new/reg.full | sed 's/|true$/ PASS/;s/|false$/ FAIL/' > runs/new/reg.txt
for f in runs/new/*.txt; do n=$(basename $f); echo "$n $(grep -c PASS $f)/$(wc -l < $f)"; [ -f runs/last/$n ] && diff <(sort runs/last/$n) <(sort $f) | grep '^[<>]' | sed 's/^</  WAS:/;s/^>/  NOW:/' || true; done
QT="$REPO/testdata/question-types"; $J PlanCheckKt "$QT/labelled-200.tsv" "$QT/questions.tsv" | head -1 | sed "s/^/tuning labels: /"; $J PlanCheckKt "$QT/labelled-heldout.tsv" | head -1 | sed "s/^/held-out labels: /"
echo "-- by learning area (scripts/harness/domains.tsv): right/total, confident wrong --"
for f in runs/new/*.txt; do n=$(basename $f .txt); [ $n = reg ] && continue
  a=$(awk -F'\t' -v n=$n '$1==n{print $2}' "$REPO/scripts/harness/domains.tsv"); echo "${a:-unsorted} $(grep -c PASS $f) $(wc -l < $f) $(cat runs/new/$n.cw 2>/dev/null || echo 0)"
done | awk '{p[$1]+=$2; t[$1]+=$3; w[$1]+=$4; W+=$4} END{for (a in p) printf "  %-10s %d/%d  confident-wrong %d\n", a, p[a], t[a], w[a]; printf "  %-10s confident-wrong %d\n", "ALL", W}' | sort
rm -rf runs/last; mv runs/new runs/last
