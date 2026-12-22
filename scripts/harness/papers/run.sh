#!/bin/bash
# run.sh <jar> <tag> set...
cd /tmp/work; J=$1; T=$2; shift 2
export OMP_THREAD_LIMIT=1 JAVA_TOOL_OPTIONS=
CP="$J:pdfbox-app.jar:kotlinc/lib/kotlin-stdlib.jar:${RES:-/tmp/work/res-base}"
for s in "$@"; do mkdir -p bench/blocks/$s; java -Dstdout.encoding=UTF-8 -cp "$CP" RealBenchKt bench/$s.q.tsv bench/$s.$T.out bench/blocks/$s 2>bench/$s.err; python3 bench/score.py $s $T; done
