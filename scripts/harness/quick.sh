#!/bin/bash
# Recompiles the engine and runs only the given set directories: for work in progress. run-all.sh is the full flip check.
# Usage: scripts/harness/quick.sh <set dir> ...   Answers go to $WORK/quick/<set>.out (a "=>!" line is a confident wrong answer).
# Needs the same WORK dir as run-all.sh.
REPO="$(cd "$(dirname "$0")/../.." && pwd)"; WORK="${WORK:-/tmp/work}"; S="$REPO/engine/src"
D=(); for d in "$@"; do D+=("$(cd "$d" && pwd)"); done
[ -d "$REPO/engine/build/resources/main" ] || { echo "Run ./gradlew :engine:processResources first"; exit 1; }
export JAVA_OPTS="${JAVA_OPTS:--Xmx3g}"; cd "$WORK" || exit 1; mkdir -p quick
./kotlinc/bin/kotlinc -nowarn -jvm-target 17 -cp pdfbox-app.jar $(find $S/main/kotlin -name '*.kt') \
  $S/test/kotlin/app/smartconvo/engine/suite/{ConversationSuite,JvmPdfGlyphs,TesseractPdf,AnswerChecks}.kt \
  "$REPO"/scripts/harness/{Checks,Dev,Probe,Reg,PlanCheck,Timing}.kt -d engine-test.jar 2>&1 | grep -A2 "error:" && exit 1
CP="engine-test.jar:pdfbox-app.jar:kotlinc/lib/kotlin-stdlib.jar:$REPO/engine/build/resources/main"
for d in "${D[@]}"; do n=$(basename "$d"); java -Dstdout.encoding=UTF-8 -cp "$CP" DevKt "$d" 2>/dev/null > "quick/$n.out"; echo "$n $(head -1 "quick/$n.out")"; done
