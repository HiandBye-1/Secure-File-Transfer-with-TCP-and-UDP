# Secure File Transfer

## Requirements
- Java JDK 25 or later
- Git

## Setup

1. Clone the repository:

```bash
git clone https://github.com/HiandBye-1/Secure-File-Transfer-with-TCP-and-UDP.git
cd Secure-File-Transfer-with-TCP-and-UDP
```

2. Compile the project:

**Windows (PowerShell):**

```powershell
New-Item -ItemType Directory -Force out
javac -d out (Get-ChildItem -Path src -Recurse -Filter *.java | Select-Object -ExpandProperty FullName)
```

**macOS / Linux:**

```bash
mkdir -p out
javac -d out $(find src -name "*.java")
```

## Running

Start the server in Terminal 1:

```powershell
java -cp out FrontEnd.ServerLauncher
```

Start the client in Terminal 2:

```powershell
java -cp out FrontEnd.MainMenu
```

Start the server before initiating a client transfer.

## Usage

- Select TCP or UDP from the client menu.
- Default port: `5000`.
- Default destination folder: `received`.
- The destination folder is created automatically if it does not exist.
- UDP requires the same shared passphrase on both the client and server.
- Use `localhost` for local testing.
- Enter the file path without surrounding quotation marks.

## File Integrity Verification

After a successful transfer, compare the SHA-256 hashes of the original and received files to verify that the file was transferred without corruption.

**Windows (PowerShell):**

```powershell
Get-FileHash "C:\path\to\original\file" -Algorithm SHA256
Get-FileHash ".\received\filename" -Algorithm SHA256
```

**macOS / Linux:**

```bash
shasum -a 256 /path/to/original/file
shasum -a 256 ./received/filename
```

The two SHA-256 hash values should be identical. If they differ, the received file does not match the original.

## Project Status

## Running Automated Tests

Run the JUnit 5 test suite (UDP security, UDP reliability/fault injection, protocol models, and input validation) from the repository root:

```bash
chmod +x scripts/run_tests.sh
./scripts/run_tests.sh

## Reproducing Tests & Network Experiments

### Prerequisites
- **Core App, Unit Tests, & Analyzer:** JDK 17+ (no external Java dependencies, no Docker required).
- **Automated Network Experiments (`tc netem`):** Docker Desktop running (builds an isolated 2-container Linux testbed with `iproute2` and `iperf3`).

# 1 Run Unit & Integration Tests
```bash
./scripts/run_tests.sh

#2
# Quick 1-repetition smoke test (~1 min)
MODE=both REPS=1 ./scripts/run_experiments.sh && ./scripts/analyze_results.sh

# Full 5-repetition benchmark suite (~4–5 min; reproduces docs/results/)
MODE=both REPS=5 ./scripts/run_experiments.sh && ./scripts/analyze_results.sh

Outputs: Raw logs are written to results/experiments/experiments.jsonl and competing_tcp.csv; tables and PNG charts are generated in results/experiments/analysis/.

Supported modes: MODE=udp, MODE=tcp, or MODE=both (default: udp, REPS=5).

Cleanup: The harness automatically resets tc netem rules and stops containers on exit. To halt manually at any time, run ./scripts/stop_all.sh

**Note:** TCP and UDP integration is still in progress.
- UDP implementation and frontend integration: In testing.
- TCP implementation and integration: In progress.
- Automated testing and network performance evaluation: Pending.
