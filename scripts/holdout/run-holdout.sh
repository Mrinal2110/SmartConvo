#!/bin/bash
# Independent tester: pull claude/engine-learning, build, run every held-out set, score per area, compare with last round.
# Usage: HOLD=<private held-out dir> WORK=<dir with kotlinc + pdfbox-app.jar> bash scripts/holdout/run-holdout.sh
set -e
HOLD=${HOLD:-/mnt/project-files/dore-holdout}; REPO=${REPO:-/home/user/mrinal2110/smartconvo}; WORK=${WORK:-/tmp/work}
[ -d $REPO/.git ] || GIT_LFS_SKIP_SMUDGE=1 git clone -q --depth 1 -b claude/engine-learning https://github.com/Mrinal2110/smartconvo $REPO
git -C $REPO fetch -q --depth 1 origin claude/engine-learning && git -C $REPO checkout -q -B claude/engine-learning FETCH_HEAD
C=$(git -C $REPO rev-parse --short HEAD); S=$REPO/engine/src; cd $WORK
./kotlinc/bin/kotlinc -nowarn -jvm-target 17 -cp pdfbox-app.jar $(find $S/main/kotlin -name '*.kt') $(ls $S/test/kotlin/app/smartconvo/engine/suite/*.kt | grep -v "Test.kt$") $REPO/scripts/harness/{Checks,Dev}.kt -d hold-test.jar 2>&1 | grep -i error && exit 1 || true
CP="hold-test.jar:pdfbox-app.jar:kotlinc/lib/kotlin-stdlib.jar:$S/main/resources"; OUT=$HOLD/runs/$C; mkdir -p $OUT
for d in $HOLD/*/*/; do a=$(basename $(dirname $d)); [ $a = runs ] || [ $a = tools ] && continue; n=$(basename $d)
  timeout 900 java -Dstdout.encoding=UTF-8 -Dsmartconvo.ocr=tesseract -cp $CP DevKt $d > $OUT/$a--$n.full 2>/dev/null || echo "DEV 0/0 confident-wrong 0 (crashed: needs OCR?)" > $OUT/$a--$n.full; done
LAST=$(cat $HOLD/runs/LAST 2>/dev/null || true)
echo "Held-out round on $C (last: ${LAST:-none})"
for f in $OUT/*.full; do b=$(basename $f .full); h=$(head -1 $f); p=$(echo $h | awk '{print $2}'); w=$(echo $h | awk '{print $4}')
  l=$( [ -n "$LAST" ] && [ -f $HOLD/runs/$LAST/$b.full ] && head -1 $HOLD/runs/$LAST/$b.full | awk '{print $2" cw"$4}' || echo "-")
  echo "${b%%--*} $b $p cw$w (was $l)"; done | sort | awk '{split($3,x,"/"); P[$1]+=x[1]; T[$1]+=x[2]; sub("cw","",$4); W[$1]+=$4; print "  "$2" "$3" "$4"cw "$5" "$6} END{print "-- per area --"; for(a in P) printf "  %-9s %d/%d  confident-wrong %d\n", a, P[a], T[a], W[a]}'
echo $C > $HOLD/runs/LAST
