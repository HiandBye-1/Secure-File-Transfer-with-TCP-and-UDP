#!/usr/bin/env bash
set -euo pipefail

# Immediately halts all active test transfers, resets tc netem rules, and tears down containers.
COMPOSE_FILE="docker/docker-compose.yml"

for c in sft-client sft-server; do
  if docker ps --format '{{.Names}}' 2>/dev/null | grep -qx "$c"; then
    docker exec "$c" pkill -9 -f "udp.UdpReceiver|util.ExperimentCli|iperf3" 2>/dev/null || true
    docker exec "$c" tc qdisc del dev eth0 root 2>/dev/null || true
  fi
done

docker compose -f "$COMPOSE_FILE" down --remove-orphans >/dev/null 2>&1 || true
echo "[stop_all] All traffic halted, tc netem rules cleared, and testbed containers stopped."