# Secure File Transfer with TCP and UDP

A Java-based client-server application that supports secure file transfers using TCP and UDP.

## Features

- TCP file transfer secured with TLS 1.3.
- UDP file transfer secured with AES-GCM encryption.
- Application-layer acknowledgments and retransmissions for UDP.
- SHA-256 file integrity verification.
- Interactive client and server menus.

## Requirements

- Java JDK 21 or later — [Download Java JDK](https://adoptium.net/).

After installation, open a terminal and verify that Java is available:

```bash
java -version
javac -version
```

If the commands are not recognized, ensure Java is added to your system PATH.

## Setup

### 1. Download the project

Download the repository by selecting **Code → Download ZIP** on GitHub.

Extract the ZIP file and open a terminal inside the extracted project directory.

Alternatively, if Git is installed:

```bash
git clone https://github.com/HiandBye-1/Secure-File-Transfer-with-TCP-and-UDP.git
cd Secure-File-Transfer-with-TCP-and-UDP
```

### 2. Compile the project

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

## Running the Application

Open two separate terminals inside the project directory.

**Terminal 1 — Server:**

```bash
java -cp out FrontEnd.ServerLauncher
```

**Terminal 2 — Client:**

```bash
java -cp out FrontEnd.MainMenu
```

Always start the server before initiating a client transfer.

## Usage

### Server Configuration

1. Select UDP or TCP.
2. Enter a port number or press Enter to use `5000`.
3. Enter a destination folder or press Enter to use `received`.
4. For UDP, enter a shared passphrase.

### Client Configuration

1. Enter the server's IP address or press Enter to use `localhost`.
2. Enter the same port number as the server.
3. Enter the absolute path of an existing file without quotation marks.
4. Select the same transfer protocol as the server.
5. For UDP, enter the same shared passphrase.

Received files are saved in the server's destination folder, which is created automatically if it does not exist.

## TCP Security

The TCP server automatically generates a TLS certificate at:

```text
certs/tcp-server.crt
```

No additional certificate configuration is required when running both the client and server from the same project directory.

When using separate computers, securely copy the generated certificate to the client's `certs` directory. Repeat this whenever the TCP server generates a new certificate.

## File Integrity Verification

The application uses SHA-256 to verify file integrity during transfers. Users can also manually compare the original and received files.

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
Both SHA-256 hashes should be identical.
