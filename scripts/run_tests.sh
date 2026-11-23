#!/usr/bin/env bash
set -euo pipefail

JUNIT_JAR="lib/junit-platform-console-standalone-1.11.4.jar"
OUT_MAIN="out/main"
OUT_TEST="out/test"

cleanup() {
  rm -rf "$OUT_TEST"
}
trap cleanup EXIT

mkdir -p "$OUT_MAIN" "$OUT_TEST" results/test-reports

javac -d "$OUT_MAIN" $(find src -name "*.java" -not -name "._*")
javac -cp "$OUT_MAIN:$JUNIT_JAR" -d "$OUT_TEST" $(find test -name "*.java" -not -name "._*")

java -jar "$JUNIT_JAR" execute \
  --class-path "$OUT_MAIN:$OUT_TEST" \
  --scan-class-path \
  --reports-dir=results/test-reports \
  --details=verbose