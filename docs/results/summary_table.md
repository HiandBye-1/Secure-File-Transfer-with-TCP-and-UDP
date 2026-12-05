# Experiment Summary Report

## 1. Transfer Performance Summary (Mean ± SD)

| Test Case | Protocol | Success | Failure % | Transfer Time (ms) | Goodput (Mbps) | Overhead (%) | Retransmissions | Recovery (ms) | Server Dupes |
| :--- | :---: | :---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| TC1_FAST | UDP | 5/5 | 0.0% | 1021.0 ± 283.4 | 1.0883 ± 0.2763 | 4.44 ± 0.45 | 0.4 ± 0.5 | 5.8 ± 8.8 | 0.2 |
| TC1_FAST | TCP | 5/5 | 0.0% | 266.8 ± 24.4 | 3.9596 ± 0.4025 | 0.10 ± 0.00 | 0.0 ± 0.0 | 0.0 | 0.0 |
| TC2_WIFI | UDP | 5/5 | 0.0% | 6691.0 ± 1106.9 | 0.1606 ± 0.0294 | 6.57 ± 1.63 | 3.2 ± 2.2 | 144.0 ± 231.4 | 0.6 |
| TC2_WIFI | TCP | 5/5 | 0.0% | 578.8 ± 131.4 | 1.8734 ± 0.3419 | 0.10 ± 0.00 | 0.0 ± 0.0 | 0.0 | 0.0 |
| TC3_CELLULAR | UDP | 5/5 | 0.0% | 18631.6 ± 1230.7 | 0.0565 ± 0.0036 | 6.39 ± 2.18 | 2.8 ± 2.7 | 111.6 ± 62.7 | 1.2 |
| TC3_CELLULAR | TCP | 5/5 | 0.0% | 1587.0 ± 493.8 | 0.6992 ± 0.1546 | 0.10 ± 0.00 | 0.0 ± 0.0 | 0.0 | 0.0 |
| TC4_OUTAGE_3S | UDP | 5/5 | 0.0% | 9668.0 ± 203.8 | 0.1085 ± 0.0022 | 11.44 ± 0.02 | 9.2 ± 0.4 | 3172.0 ± 221.4 | 0.8 |
| TC4_OUTAGE_3S | TCP | 5/5 | 0.0% | 4610.0 ± 71.5 | 0.2275 ± 0.0035 | 0.10 ± 0.00 | 0.0 ± 0.0 | 0.0 | 0.0 |
| TC5_COMPETING_TCP | UDP | 5/5 | 0.0% | 5165.6 ± 608.1 | 0.2051 ± 0.0223 | 4.78 ± 1.05 | 1.0 ± 1.2 | 124.4 ± 231.7 | 0.4 |
| TC5_COMPETING_TCP | TCP | 5/5 | 0.0% | 478.2 ± 13.3 | 2.1941 ± 0.0594 | 0.10 ± 0.00 | 0.0 ± 0.0 | 0.0 | 0.0 |
| TC7_BW_CHANGE | UDP | 5/5 | 0.0% | 8135.6 ± 1302.0 | 0.1313 ± 0.0189 | 7.05 ± 2.10 | 3.8 ± 2.3 | 56.8 ± 9.4 | 2.4 |
| TC7_BW_CHANGE | TCP | 5/5 | 0.0% | 5140.6 ± 8146.8 | 0.5711 ± 0.2897 | 0.10 ± 0.00 | 0.0 ± 0.0 | 0.0 | 0.0 |

## 2. Protocol Comparison (UDP vs. TCP)

| Test Case | UDP Time (ms) | TCP Time (ms) | Speedup (UDP vs TCP) | UDP Goodput (Mbps) | TCP Goodput (Mbps) | UDP Overhead (%) | TCP Overhead (%) |
| :--- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| TC1_FAST | 1021.0 | 266.8 | TCP 3.83x faster | 1.0883 | 3.9596 | 4.44% | 0.10% |
| TC2_WIFI | 6691.0 | 578.8 | TCP 11.56x faster | 0.1606 | 1.8734 | 6.57% | 0.10% |
| TC3_CELLULAR | 18631.6 | 1587.0 | TCP 11.74x faster | 0.0565 | 0.6992 | 6.39% | 0.10% |
| TC4_OUTAGE_3S | 9668.0 | 4610.0 | TCP 2.10x faster | 0.1085 | 0.2275 | 11.44% | 0.10% |
| TC5_COMPETING_TCP | 5165.6 | 478.2 | TCP 10.80x faster | 0.2051 | 2.1941 | 4.78% | 0.10% |
| TC7_BW_CHANGE | 8135.6 | 5140.6 | TCP 1.58x faster | 0.1313 | 0.5711 | 7.05% | 0.10% |

## Competing TCP Flow Coexistence (TC5)

| Test Case | Active Protocol | Runs | Competing TCP Throughput (Mbps) | Range (Mbps) | Mean Competing Bytes |
| :--- | :---: | :---: | ---: | :---: | ---: |
| TC5_COMPETING_TCP | UDP | 5 | 5.93 ± 0.87 | 4.91 – 7.31 | 7,444,890 |
| TC5_COMPETING_TCP | TCP | 5 | 5.93 ± 0.83 | 4.91 – 6.79 | 7,444,890 |

## Security Event Verification (TC6)

| Protocol | Event Type | Rejected Count |
| :---: | :--- | ---: |
| TCP | `UNTRUSTED_CERT_OR_TRANSFER_REJECTED` | 1 |
| UDP | `STALE_START_REPLAY_REJECTED` | 1 |
| UDP | `TAMPERED_OR_AUTH_FAILED` | 1 |
| UDP | `UNKNOWN_SESSION_REPLAY_REJECTED` | 1 |
