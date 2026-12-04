#!/usr/bin/env bash
set -euo pipefail

# Repeatable experiment harness (6 core test cases x REPS repetitions).
# Usage:
#   ./scripts/run_experiments.sh                # default: MODE=udp REPS=5
#   REPS=1 ./scripts/run_experiments.sh         # quick smoke test
#   MODE=both REPS=1 ./scripts/run_experiments.sh
#   MODE=both REPS=5 ./scripts/run_experiments.sh

MODE="${MODE:-udp}"
REPS="${REPS:-5}"
FILE_SIZE_BYTES="${FILE_SIZE_BYTES:-131072}"   # 128 KiB (128 chunks)
UDP_PORT="${UDP_PORT:-9090}"
TCP_PORT="${TCP_PORT:-9091}"
PASSPHRASE="${PASSPHRASE:-exp-test-passphrase}"
COMPOSE_FILE="docker/docker-compose.yml"
EXP_DIR="results/experiments"
LOG_FILE="${EXP_DIR}/experiments.jsonl"
COMPETING_CSV="${EXP_DIR}/competing_tcp.csv"
PAYLOAD_FILE="${EXP_DIR}/payload_${FILE_SIZE_BYTES}.bin"
TCP_CERT_FILE="${EXP_DIR}/tcp_server.crt"
WRONG_CERT_FILE="${EXP_DIR}/wrong_server.crt"

cleanup() {
  ./scripts/stop_all.sh
}
trap cleanup INT TERM EXIT

mkdir -p "$EXP_DIR"
rm -f "$LOG_FILE" "$COMPETING_CSV" "$TCP_CERT_FILE" "$WRONG_CERT_FILE"
echo "run_id,test_case,network_profile,protocol,competing_tcp_mbps,competing_bytes" > "$COMPETING_CSV"

echo "[1/5] Starting isolated Docker testbed..."
docker compose -f "$COMPOSE_FILE" up -d --build

echo "[2/5] Compiling Java sources inside container..."
docker exec sft-server bash -lc '
  rm -rf out/exp && mkdir -p out/exp
  find src -name "*.java" > /tmp/sources.txt
  javac -d out/exp @/tmp/sources.txt
'

echo "[3/5] Generating deterministic ${FILE_SIZE_BYTES}-byte test payload..."
docker exec sft-client java -cp out/exp util.ExperimentCli gen-file "$PAYLOAD_FILE" "$FILE_SIZE_BYTES" 1337

# Start background iperf3 server for TC5 competing TCP flow
docker exec sft-server iperf3 -s -D

start_udp_server() {
  local run_id="$1"
  local test_case="$2"
  local profile="$3"
  local recv_dir="/tmp/recv_${run_id}"

  docker exec sft-server pkill -9 -f "[u]dp.UdpReceiver" 2>/dev/null || true
  while docker exec sft-server pgrep -f "[u]dp.UdpReceiver" >/dev/null 2>&1; do
    sleep 0.1
  done

  docker exec sft-server rm -rf "${recv_dir}"
  docker exec sft-server mkdir -p "${recv_dir}"
  docker exec -d sft-server bash -lc \
    "exec java \
      -Dtransfer.log.file='${LOG_FILE}' \
      -Dtransfer.run.id='${run_id}' \
      -Dtransfer.test.case='${test_case}' \
      -Dtransfer.net.profile='${profile}' \
      -cp out/exp udp.UdpReceiver '${UDP_PORT}' '${recv_dir}' '${PASSPHRASE}' \
      >/tmp/server_${run_id}.log 2>&1"

  for _ in $(seq 1 50); do
    if docker exec sft-server ss -uln | grep -Eq ":${UDP_PORT}([[:space:]]|$)"; then
      return 0
    fi
    sleep 0.1
  done

  echo "ERROR: UdpReceiver failed to bind UDP port ${UDP_PORT} for${run_id}:" >&2
  docker exec sft-server cat "/tmp/server_${run_id}.log" >&2 || true
  return 1
}

run_udp_transfer() {
  local run_id="$1"
  local test_case="$2"
  local profile="$3"

  docker exec sft-client java \
    -Dtransfer.log.file="$LOG_FILE" \
    -Dtransfer.run.id="$run_id" \
    -Dtransfer.test.case="$test_case" \
    -Dtransfer.net.profile="$profile" \
    -cp out/exp util.ExperimentCli udp-send server "$UDP_PORT" "$PAYLOAD_FILE" "$PASSPHRASE" || true
}

start_tcp_server() {
  local run_id="$1"
  local test_case="$2"
  local profile="$3"
  local recv_dir="/tmp/recv_${run_id}"

  docker exec sft-server pkill -9 -f "[E]xperimentCli tcp-server" 2>/dev/null || true
  while docker exec sft-server pgrep -f "[E]xperimentCli tcp-server" >/dev/null 2>&1; do
    sleep 0.1
  done

  rm -f "$TCP_CERT_FILE"
  docker exec sft-server rm -rf "${recv_dir}"
  docker exec sft-server mkdir -p "${recv_dir}"
  docker exec -d sft-server bash -lc \
    "exec java \
      -Dtransfer.log.file='${LOG_FILE}' \
      -Dtransfer.run.id='${run_id}' \
      -Dtransfer.test.case='${test_case}' \
      -Dtransfer.net.profile='${profile}' \
      -cp out/exp util.ExperimentCli tcp-server '${TCP_PORT}' '${recv_dir}' '${TCP_CERT_FILE}' \
      >/tmp/server_${run_id}.log 2>&1"

  for _ in $(seq 1 80); do
    if [[ -s "$TCP_CERT_FILE" ]] && docker exec sft-server ss -tln | grep -Eq ":${TCP_PORT}([[:space:]]|$)"; then
      return 0
    fi
    sleep 0.1
  done

  echo "ERROR: TcpReceiver failed to bind TCP port ${TCP_PORT} for${run_id}:" >&2
  docker exec sft-server cat "/tmp/server_${run_id}.log" >&2 || true
  return 1
}

run_tcp_transfer() {
  local run_id="$1"
  local test_case="$2"
  local profile="$3"

  docker exec sft-client java \
    -Dtransfer.log.file="$LOG_FILE" \
    -Dtransfer.run.id="$run_id" \
    -Dtransfer.test.case="$test_case" \
    -Dtransfer.net.profile="$profile" \
    -cp out/exp util.ExperimentCli tcp-send server "$TCP_PORT" "$PAYLOAD_FILE" "$TCP_CERT_FILE" || true
}

echo "[4/5] Running core experiment cases (MODE=${MODE}, REPS=${REPS})..."

# TC1 - TC3: Required three network profiles
for pair in "TC1_FAST:fast" "TC2_WIFI:wifi" "TC3_CELLULAR:cellular"; do
  tc_name="${pair%%:*}"
  profile="${pair##*:}"
  for rep in $(seq 1 "$REPS"); do
    run_id="${tc_name}_rep${rep}"
    seed=$((100 + rep))
    echo "  -> ${run_id} (${profile}, seed=${seed})"
    ./scripts/netem_profile.sh "$profile" "$seed"
    if [[ "$MODE" == "udp" || "$MODE" == "both" ]]; then
      start_udp_server "$run_id" "$tc_name" "$profile"
      run_udp_transfer "$run_id" "$tc_name" "$profile"
    fi
    if [[ "$MODE" == "tcp" || "$MODE" == "both" ]]; then
      start_tcp_server "${run_id}_tcp" "$tc_name" "$profile"
      run_tcp_transfer "${run_id}_tcp" "$tc_name" "$profile"
    fi
  done
done

# TC4: 3-second mid-transfer interruption under WiFi profile
for rep in $(seq 1 "$REPS"); do
  run_id="TC4_OUTAGE_3S_rep${rep}"
  seed=$((200 + rep))
  echo "  -> ${run_id} (wifi + 3s blackhole)"
  ./scripts/netem_profile.sh wifi "$seed"
  if [[ "$MODE" == "udp" || "$MODE" == "both" ]]; then
    start_udp_server "$run_id" "TC4_OUTAGE_3S" "wifi_outage_3s"
    run_udp_transfer "$run_id" "TC4_OUTAGE_3S" "wifi_outage_3s" &
    client_pid=$!
    sleep 1.0
    ./scripts/netem_profile.sh blackhole "$seed"
    sleep 3.0
    ./scripts/netem_profile.sh wifi "$seed"
    wait "$client_pid" || true
  fi
  if [[ "$MODE" == "tcp" || "$MODE" == "both" ]]; then
    start_tcp_server "${run_id}_tcp" "TC4_OUTAGE_3S" "wifi_outage_3s"
    run_tcp_transfer "${run_id}_tcp" "TC4_OUTAGE_3S" "wifi_outage_3s" &
    client_pid=$!
    sleep 0.3
    ./scripts/netem_profile.sh blackhole "$seed"
    sleep 3.0
    ./scripts/netem_profile.sh wifi "$seed"
    wait "$client_pid" || true
  fi
done

# TC5: Competing TCP transfer sharing the WiFi link
for rep in $(seq 1 "$REPS"); do
  run_id="TC5_COMPETING_TCP_rep${rep}"
  seed=$((300 + rep))
  echo "  -> ${run_id} (wifi + competing TCP)"
  ./scripts/netem_profile.sh wifi "$seed"
  if [[ "$MODE" == "udp" || "$MODE" == "both" ]]; then
    iperf_out="${EXP_DIR}/iperf_${run_id}.json"
    start_udp_server "$run_id" "TC5_COMPETING_TCP" "wifi_competing_tcp"
    docker exec sft-client iperf3 -c server -t 10 -J > "$iperf_out" &
    iperf_pid=$!
    sleep 1.0
    run_udp_transfer "$run_id" "TC5_COMPETING_TCP" "wifi_competing_tcp"
    wait "$iperf_pid" || true

    comp_bps=$({ grep '"bits_per_second"' "$iperf_out" || true; } | tail -n 1 | sed -E 's/[^0-9.]//g')
    comp_bytes=$({ grep '"bytes"' "$iperf_out" || true; } | tail -n 1 | sed -E 's/[^0-9]//g')
    comp_mbps=$(awk -v b="${comp_bps:-0}" 'BEGIN { printf "%.4f", b / 1000000.0 }')
    echo "${run_id},TC5_COMPETING_TCP,wifi_competing_tcp,UDP,${comp_mbps},${comp_bytes:-0}" >> "$COMPETING_CSV"
  fi
  if [[ "$MODE" == "tcp" || "$MODE" == "both" ]]; then
    iperf_tcp_out="${EXP_DIR}/iperf_${run_id}_tcp.json"
    start_tcp_server "${run_id}_tcp" "TC5_COMPETING_TCP" "wifi_competing_tcp"
    docker exec sft-client iperf3 -c server -t 10 -J > "$iperf_tcp_out" &
    iperf_pid=$!
    sleep 1.0
    run_tcp_transfer "${run_id}_tcp" "TC5_COMPETING_TCP" "wifi_competing_tcp"
    wait "$iperf_pid" || true

    comp_bps=$({ grep '"bits_per_second"' "$iperf_tcp_out" || true; } | tail -n 1 | sed -E 's/[^0-9.]//g')
    comp_bytes=$({ grep '"bytes"' "$iperf_tcp_out" || true; } | tail -n 1 | sed -E 's/[^0-9]//g')
    comp_mbps=$(awk -v b="${comp_bps:-0}" 'BEGIN { printf "%.4f", b / 1000000.0 }')
    echo "${run_id}_tcp,TC5_COMPETING_TCP,wifi_competing_tcp,TCP,${comp_mbps},${comp_bytes:-0}" >> "$COMPETING_CSV"
  fi
done
# TC7: Sudden bandwidth drop mid-transfer (WiFi 30 Mbit/s -> 1 Mbit/s)
for rep in $(seq 1 "$REPS"); do
  run_id="TC7_BW_CHANGE_rep${rep}"
  seed=$((400 + rep))
  echo "  -> ${run_id} (wifi 30mbit -> 1mbit mid-transfer)"
  ./scripts/netem_profile.sh wifi "$seed"
  if [[ "$MODE" == "udp" || "$MODE" == "both" ]]; then
    start_udp_server "$run_id" "TC7_BW_CHANGE" "wifi_to_1mbit"
    run_udp_transfer "$run_id" "TC7_BW_CHANGE" "wifi_to_1mbit" &
    client_pid=$!
    sleep 1.5
    ./scripts/netem_profile.sh bw_low "$seed"
    wait "$client_pid" || true
  fi
  if [[ "$MODE" == "tcp" || "$MODE" == "both" ]]; then
    ./scripts/netem_profile.sh wifi "$seed"
    start_tcp_server "${run_id}_tcp" "TC7_BW_CHANGE" "wifi_to_1mbit"
    run_tcp_transfer "${run_id}_tcp" "TC7_BW_CHANGE" "wifi_to_1mbit" &
    client_pid=$!
    sleep 0.25
    ./scripts/netem_profile.sh bw_low "$seed"
    wait "$client_pid" || true
  fi
done
# TC6: Isolated security verification (UDP tampered/replay + TCP untrusted cert)
./scripts/netem_profile.sh clear
if [[ "$MODE" == "udp" || "$MODE" == "both" ]]; then
  echo "  -> TC6_SECURITY_ISOLATED UDP (tampered + stale START + unknown session)"
  start_udp_server "TC6_SECURITY_rep1" "TC6_SECURITY_ISOLATED" "isolated_bridge"
  docker exec sft-client java \
    -Dtransfer.log.file="$LOG_FILE" \
    -Dtransfer.run.id="TC6_SECURITY_rep1" \
    -Dtransfer.test.case="TC6_SECURITY_ISOLATED" \
    -Dtransfer.net.profile="isolated_bridge" \
    -cp out/exp util.ExperimentCli security-probe server "$UDP_PORT" "$PASSPHRASE"
fi
if [[ "$MODE" == "tcp" || "$MODE" == "both" ]]; then
  echo "  -> TC6_SECURITY_ISOLATED TCP (untrusted server certificate)"
  start_tcp_server "TC6_SECURITY_tcp_rep1" "TC6_SECURITY_ISOLATED" "isolated_bridge"
  docker exec sft-client java \
    -Dtransfer.log.file="$LOG_FILE" \
    -Dtransfer.run.id="TC6_SECURITY_tcp_rep1" \
    -Dtransfer.test.case="TC6_SECURITY_ISOLATED" \
    -Dtransfer.net.profile="isolated_bridge" \
    -cp out/exp util.ExperimentCli tcp-security-probe server "$TCP_PORT" "$PAYLOAD_FILE" "$WRONG_CERT_FILE"
fi

echo "[5/5] Experiment suite complete."
echo "  Structured logs : ${LOG_FILE}"
echo "  Competing TCP   : ${COMPETING_CSV}"
