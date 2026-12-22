#!/bin/bash
# delta.sh <jar>: compile only the changed engine files against the original build
cd /home/user/smartconvo; F=$( (git diff --name-only bd1160c; git ls-files -o --exclude-standard) | grep 'engine/src/main/kotlin.*\.kt$' | sort -u)
JAVA_OPTS="-Xmx3g" /tmp/work/kotlinc/bin/kotlinc -nowarn -jvm-target 17 -cp /tmp/work/pdfbox-app.jar:/tmp/work/base.jar -Xfriend-paths=/tmp/work/base.jar $F -d $1 2>&1 | grep -A3 "error:" && exit 1; exit 0
