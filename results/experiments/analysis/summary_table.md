# Experiment Summary Report

## 1. Transfer Performance Summary (Mean ± SD)

| Test Case | Protocol | Success | Failure % | Transfer Time (ms) | Goodput (Mbps) | Overhead (%) | Retransmissions | Recovery (ms) | Server Dupes |
| :--- | :---: | :---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| TC1_FAST | UDP | 5/5 | 0.0% | 931.4 ± 244.1 | 1.1735 ± 0.2277 | 4.28 ± 0.36 | 0.2 ± 0.4 | 3.8 ± 8.5 | 0.2 |
| TC1_FAST | TCP | 5/5 | 0.0% | 275.0 ± 26.4 | 3.8454 ± 0.4223 | 0.10 ± 0.00 | 0.0 ± 0.0 | 0.0 | 0.0 |
| TC2_WIFI | UDP | 5/5 | 0.0% | 6035.6 ± 511.0 | 0.1747 ± 0.0149 | 5.74 ± 0.81 | 2.0 ± 1.0 | 46.0 ± 6.6 | 1.0 |
| TC2_WIFI | TCP | 5/5 | 0.0% | 605.0 ± 152.3 | 1.8184 ± 0.4234 | 0.10 ± 0.00 | 0.0 ± 0.0 | 0.0 | 0.0 |
| TC3_CELLULAR | UDP | 5/5 | 0.0% | 18851.2 ± 1080.3 | 0.0558 ± 0.0030 | 6.73 ± 1.48 | 3.4 ± 2.2 | 147.0 ± 9.9 | 1.4 |
| TC3_CELLULAR | TCP | 5/5 | 0.0% | 1635.0 ± 343.6 | 0.6599 ± 0.1110 | 0.10 ± 0.00 | 0.0 ± 0.0 | 0.0 | 0.0 |
| TC4_OUTAGE_3S | UDP | 5/5 | 0.0% | 9450.4 ± 634.5 | 0.1114 ± 0.0077 | 11.27 ± 1.06 | 8.8 ± 1.3 | 3170.6 ± 228.9 | 1.4 |
| TC4_OUTAGE_3S | TCP | 5/5 | 0.0% | 4407.0 ± 106.7 | 0.2380 ± 0.0057 | 0.10 ± 0.00 | 0.0 ± 0.0 | 0.0 | 0.0 |
| TC5_COMPETING_TCP | UDP | 5/5 | 0.0% | 6357.8 ± 673.3 | 0.1664 ± 0.0180 | 6.88 ± 1.09 | 3.4 ± 1.3 | 41.2 ± 4.1 | 1.4 |
| TC5_COMPETING_TCP | TCP | 5/5 | 0.0% | 472.6 ± 13.3 | 2.2201 ± 0.0604 | 0.10 ± 0.00 | 0.0 ± 0.0 | 0.0 | 0.0 |
| TC7_BW_CHANGE | UDP | 5/5 | 0.0% | 7800.2 ± 1506.7 | 0.1384 ± 0.0263 | 6.89 ± 2.06 | 3.6 ± 2.9 | 47.8 ± 28.0 | 1.4 |
| TC7_BW_CHANGE | TCP | 5/5 | 0.0% | 1491.8 ± 100.7 | 0.7054 ± 0.0457 | 0.10 ± 0.00 | 0.0 ± 0.0 | 0.0 | 0.0 |

## 2. Protocol Comparison (UDP vs. TCP)

| Test Case | UDP Time (ms) | TCP Time (ms) | Speedup (UDP vs TCP) | UDP Goodput (Mbps) | TCP Goodput (Mbps) | UDP Overhead (%) | TCP Overhead (%) |
| :--- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| TC1_FAST | 931.4 | 275.0 | TCP 3.39x faster | 1.1735 | 3.8454 | 4.28% | 0.10% |
| TC2_WIFI | 6035.6 | 605.0 | TCP 9.98x faster | 0.1747 | 1.8184 | 5.74% | 0.10% |
| TC3_CELLULAR | 18851.2 | 1635.0 | TCP 11.53x faster | 0.0558 | 0.6599 | 6.73% | 0.10% |
| TC4_OUTAGE_3S | 9450.4 | 4407.0 | TCP 2.14x faster | 0.1114 | 0.2380 | 11.27% | 0.10% |
| TC5_COMPETING_TCP | 6357.8 | 472.6 | TCP 13.45x faster | 0.1664 | 2.2201 | 6.88% | 0.10% |
| TC7_BW_CHANGE | 7800.2 | 1491.8 | TCP 5.23x faster | 0.1384 | 0.7054 | 6.89% | 0.10% |

## Competing TCP Flow Coexistence (TC5)

| Test Case | Active Protocol | Runs | Competing TCP Throughput (Mbps) | Range (Mbps) | Mean Competing Bytes |
| :--- | :---: | :---: | ---: | :---: | ---: |
| TC5_COMPETING_TCP | UDP | 5 | 6.06 ± 1.24 | 4.70 – 7.63 | 7,602,176 |
| TC5_COMPETING_TCP | TCP | 5 | 7.06 ± 1.20 | 5.43 – 8.67 | 8,860,467 |

## Security Event Verification (TC6)

| Protocol | Event Type | Rejected Count |
| :---: | :--- | ---: |
| TCP | `UNTRUSTED_CERT_OR_TRANSFER_REJECTED` | 1 |
| UDP | `STALE_START_REPLAY_REJECTED` | 1 |
| UDP | `TAMPERED_OR_AUTH_FAILED` | 1 |
| UDP | `UNKNOWN_SESSION_REPLAY_REJECTED` | 1 |
