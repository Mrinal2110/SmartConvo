#!/bin/bash
# build.sh <repo> <jar>
cd /tmp/work; S=$1/engine/src
./kotlinc/bin/kotlinc -nowarn -jvm-target 17 -cp pdfbox-app.jar $(find $S/main/kotlin -name '*.kt') $S/test/kotlin/app/smartconvo/engine/suite/{ConversationSuite,JvmPdfGlyphs,TesseractPdf,AnswerChecks}.kt $1/scripts/harness/{Checks,Dev,Probe,Reg,PlanCheck}.kt bench/RealBench.kt -d $2 2>&1 | grep -A3 "error:" 
ls -la $2
