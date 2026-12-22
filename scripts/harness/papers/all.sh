#!/bin/bash
# all.sh <jar> <tag> set... in parallel
J=$1;T=$2;shift 2; for s in "$@"; do timeout 100 /tmp/work/bench/run.sh $J:/tmp/work/base.jar $T $s > /tmp/work/bench/$s.$T.sum 2>&1 & done; wait; for s in "$@"; do echo "== $s"; tail -12 /tmp/work/bench/$s.$T.sum; done
