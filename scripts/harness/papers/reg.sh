#!/bin/bash
# reg.sh <classpath jars> <tag>: every committed question set, four at a time
cd /tmp/work; export OMP_THREAD_LIMIT=1 OUT=/tmp/work/runs/$2 CP="$1:pdfbox-app.jar:kotlinc/lib/kotlin-stdlib.jar:/tmp/work/res-base" T=/home/user/smartconvo/testdata; rm -rf $OUT; mkdir -p $OUT
one(){ n=$(basename $1); timeout 400 java -Dstdout.encoding=UTF-8 -cp $CP DevKt $1 2>/dev/null > $OUT/$n.full || echo "!! $n"; grep -E "^(PASS|FAIL)" $OUT/$n.full | sed 's/ | want.*//' | sort > $OUT/$n.txt; }; export -f one
(for d in $T/*/; do [ -f $d/questions.tsv ] && head -50 $d/questions.tsv | grep -v '^#' | awk -F'\t' 'NF==5{f=1} END{exit !f}' && echo $d; done) | xargs -P4 -I{} bash -c 'one {}'
java -Dstdout.encoding=UTF-8 -cp $CP RegKt $T $OUT/reg.full >/dev/null 2>&1; cut -d'|' -f1-3 $OUT/reg.full | sed 's/|true$/ PASS/;s/|false$/ FAIL/' | sort > $OUT/reg.txt; echo done > $OUT/DONE
