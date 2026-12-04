#!/usr/bin/env bash
set -euo pipefail

JSONL_FILE="${1:-results/experiments/experiments.jsonl}"
COMPETING_CSV="${2:-results/experiments/competing_tcp.csv}"
OUT_DIR="${3:-results/experiments/analysis}"

mkdir -p out/analysis
javac -d out/analysis src/util/ExperimentAnalyzer.java
java -Djava.awt.headless=true -cp out/analysis util.ExperimentAnalyzer \
  "$JSONL_FILE" "$COMPETING_CSV" "$OUT_DIR"