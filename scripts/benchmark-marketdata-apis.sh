#!/usr/bin/env bash
# Each API runs in its own JVM with a harness compiled for its method signatures.
set -euo pipefail

TASK_ROOT=$(cd "$(dirname "$0")/.." && pwd)
TASK_BASELINE=${1:-3169406f9a4e9c6c440468d74834e6979887c76e}
# This harness calls the original double-valued getValue method on baseline classes.
TASK_SCALAR_HARNESS=4cf4af2c45b7354a9a8fb26f57f6394500041eda
TASK_OUTPUT=${2:-"$TASK_ROOT/docs/benchmarks/marketdata-three-api-$(date +%Y%m%d-%H%M%S)"}
TASK_WORK=$(mktemp -d "${TMPDIR:-/tmp}/finmath-api-benchmark.XXXXXX")
TASK_JAVA=${JAVA_HOME:+"$JAVA_HOME/bin/"}java
mkdir -p "$TASK_WORK/baseline" "$TASK_WORK/scalar-harness" "$TASK_OUTPUT"

git -C "$TASK_ROOT" archive "$TASK_BASELINE" | tar -x -C "$TASK_WORK/baseline"
mvn -f "$TASK_WORK/baseline/pom.xml" -Pjava-11,marketdata2-jmh -Dmaven.buildNumber.skip=true -DskipTests test-compile dependency:build-classpath \
	-DincludeScope=test -Dmdep.outputFile="$TASK_WORK/baseline-dependencies.txt"
git -C "$TASK_ROOT" archive "$TASK_SCALAR_HARNESS" | tar -x -C "$TASK_WORK/scalar-harness"
mvn -f "$TASK_WORK/scalar-harness/pom.xml" -Pjava-11,marketdata-jmh -Dmaven.buildNumber.skip=true -DskipTests test-compile
mvn -f "$TASK_ROOT/pom.xml" -Pjava-11,marketdata-jmh -DskipTests test-compile dependency:build-classpath \
	-DincludeScope=test -Dmdep.outputFile="$TASK_WORK/dependencies.txt"
TASK_DEPS=$(cat "$TASK_WORK/dependencies.txt")
TASK_OLD_DEPS=$(cat "$TASK_WORK/baseline-dependencies.txt")
TASK_OLD_CP="$TASK_WORK/baseline/target/classes:$TASK_WORK/scalar-harness/target/test-classes:$TASK_OLD_DEPS"
TASK_OLD_RISK_CP="$TASK_WORK/baseline/target/classes:$TASK_WORK/baseline/target/test-classes:$TASK_OLD_DEPS"
TASK_NEW_CP="$TASK_ROOT/target/classes:$TASK_ROOT/target/test-classes:$TASK_DEPS"

"$TASK_JAVA" -cp "$TASK_OLD_CP" org.openjdk.jmh.Main \
	'net.finmath.marketdata.calibration.MarketdataApiJmhBenchmark.doubleApi.*' \
	-p bookCopies=1 -foe true -prof gc -rf json -rff "$TASK_OUTPUT/old-double-api.json" | tee "$TASK_OUTPUT/old-double-api.log"
"$TASK_JAVA" -cp "$TASK_NEW_CP" org.openjdk.jmh.Main \
	'net.finmath.marketdata.calibration.MarketdataApiJmhBenchmark.*' \
	-p bookCopies=1 -foe true -prof gc -rf json -rff "$TASK_OUTPUT/new-apis.json" | tee "$TASK_OUTPUT/new-apis.log"

# Scaling: only book PV varies with this parameter; avoid repeating single-swap/calibration cases.
"$TASK_JAVA" -cp "$TASK_OLD_CP" org.openjdk.jmh.Main \
	'net.finmath.marketdata.calibration.MarketdataApiJmhBenchmark.doubleApiBookPV' \
	-p bookCopies=32 -foe true -prof gc -rf json -rff "$TASK_OUTPUT/old-double-scaling.json" | tee "$TASK_OUTPUT/old-double-scaling.log"
"$TASK_JAVA" -cp "$TASK_NEW_CP" org.openjdk.jmh.Main \
	'net.finmath.marketdata.calibration.MarketdataApiJmhBenchmark.*BookPV' \
	-p bookCopies=32 -foe true -prof gc -rf json -rff "$TASK_OUTPUT/new-api-scaling.json" | tee "$TASK_OUTPUT/new-api-scaling.log"

"$TASK_JAVA" -cp "$TASK_NEW_CP" org.openjdk.jmh.Main \
	'net.finmath.marketdata.calibration.OIS3MCurveJmhBenchmark.*' \
	-foe true -prof gc -rf json -rff "$TASK_OUTPUT/current-risk.json" | tee "$TASK_OUTPUT/current-risk.log"

# Genuine primitive finite differences, retaining the baseline's benchmark class.
"$TASK_JAVA" -cp "$TASK_OLD_RISK_CP" org.openjdk.jmh.Main \
	'net.finmath.marketdata2.calibration.OIS3MCurveJmhBenchmark.primitive(ParameterBumps|QuoteBumpRecalibrate)' \
	-foe true -prof gc -rf json -rff "$TASK_OUTPUT/old-double-risk.json" | tee "$TASK_OUTPUT/old-double-risk.log"

# Independent per-thread snapshots, with complete quote risk per request.
"$TASK_JAVA" -cp "$TASK_NEW_CP" org.openjdk.jmh.Main \
	'net.finmath.marketdata.calibration.OIS3MCurveJmhBenchmark.existingSnapshotQuoteRisk' \
	-t 4 -foe true -prof gc -rf json -rff "$TASK_OUTPUT/current-risk-concurrent.json" | tee "$TASK_OUTPUT/current-risk-concurrent.log"

# Untimed heap observations; pool peaks are separate and are not process RSS.
"$TASK_JAVA" -Xms512m -Xmx512m -XX:-DisableExplicitGC -cp "$TASK_NEW_CP" \
	net.finmath.marketdata.calibration.MarketdataMemoryProbe | tee "$TASK_OUTPUT/current-memory.log"
