#!/usr/bin/env bash
set -euo pipefail

# Applies symmetric tc netem rules to sft-client and sft-server.
# Usage: ./scripts/netem_profile.sh <fast|wifi|cellular|blackhole|clear> [seed]

PROFILE="${1:-clear}"
SEED="${2:-42}"
CONTAINERS=("sft-client" "sft-server")

apply_qdisc() {
  local container="$1"
  local rate="$2"
  local delay="$3"
  local loss="$4"

  if ! docker exec "$container" tc qdisc replace dev eth0 root netem \
      delay "${delay}ms" loss random "${loss}%" rate "${rate}mbit" limit 1000 seed "$SEED" 2>/dev/null; then
    docker exec "$container" tc qdisc replace dev eth0 root netem \
      delay "${delay}ms" loss random "${loss}%" rate "${rate}mbit" limit 1000
  fi
}

case "$PROFILE" in
  fast)
    for c in "${CONTAINERS[@]}"; do apply_qdisc "$c" 100 2 0.1; done
    ;;
  wifi)
    for c in "${CONTAINERS[@]}"; do apply_qdisc "$c" 30 15 1.0; done
    ;;
  cellular)
    for c in "${CONTAINERS[@]}"; do apply_qdisc "$c" 10 60 1.5; done
    ;;
    bw_low)
    for c in "${CONTAINERS[@]}"; do apply_qdisc "$c" 1 15 1.0; done
    ;;
  blackhole)
    for c in "${CONTAINERS[@]}"; do
      docker exec "$c" tc qdisc replace dev eth0 root netem loss 100%
    done
    ;;
  clear)
    for c in "${CONTAINERS[@]}"; do
      docker exec "$c" tc qdisc del dev eth0 root 2>/dev/null || true
    done
    ;;
  *)
    echo "Unknown profile: $PROFILE (expected fast|wifi|cellular|blackhole|clear)" >&2
    exit 1
    ;;
esac