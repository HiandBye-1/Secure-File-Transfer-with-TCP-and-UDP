
# Secure File Transfer with TCP and UDP

A Java-based client-server application that supports secure and reliable file transfers using TCP and UDP.

## Features

- TCP file transfer secured with TLS 1.3.
- UDP file transfer secured with AES-256-GCM.
- UDP acknowledgments, sequence numbers, and retransmissions.
- SHA-256 file integrity verification.
- Replay and tampering protection.
- Multiple client connections.
- Interactive client and server menus.
- Automated testing and network performance evaluation.

## Requirements

- Java JDK 17 or later — [Download Java JDK](https://adoptium.net/).
- Docker with Docker Compose (optional, for network experiments only).

Verify Java installation:

```bash
java -version
javac -version
```

Ensure Java is added to your system PATH.

## Setup

### 1. Download the Project

Download the repository using **Code → Download ZIP**, extract it, and open a terminal inside the project directory.

Alternatively, if Git is installed:

```bash
git clone https://github.com/HiandBye-1/Secure-File-Transfer-with-TCP-and-UDP.git
cd Secure-File-Transfer-with-TCP-and-UDP
```

### 2. Compile the Project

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

Always start the server before initiating a transfer.

## Usage

### Server

1. Select TCP or UDP.
2. Enter a port or press Enter to use `5000`.
3. Enter a destination folder or press Enter to use `received`.
4. For UDP, enter a shared passphrase.

### Client

1. Enter the server's IP address or press Enter to use `localhost`.
2. Enter the server's port.
3. Enter the absolute path of an existing file without quotation marks.
4. Select the same protocol as the server.
5. For UDP, enter the same shared passphrase.

Successfully verified files are saved in the server's designated directory.

## TCP Security

The TCP server automatically generates a TLS certificate at:

```text
certs/tcp-server.crt
```

No additional configuration is required when both applications run from the same project directory.

When using separate computers, securely copy the generated certificate into the client's `certs` directory. Repeat this whenever the server generates a new certificate.

## File Integrity Verification

The application automatically verifies transferred files using SHA-256. Users can also manually compare file hashes.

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

Both hashes should be identical.

## Automated Testing (Optional)

JUnit 5 tests cover TCP and UDP transfers, concurrent clients, file integrity, packet loss, retransmissions, security, failure handling, and input validation.

Run from the repository root using a Bash-compatible terminal:

```bash
chmod +x scripts/run_tests.sh
./scripts/run_tests.sh
```

Test reports are generated in `results/test-reports/`.

## Network Experiments (Optional)

Requires Docker with Docker Compose and a Bash-compatible terminal.

The experiment suite evaluates TCP and UDP under different bandwidth, latency, packet loss, network interruption, and competing traffic conditions.

**Quick test:**

```bash
MODE=both REPS=1 ./scripts/run_experiments.sh
./scripts/analyze_results.sh
```

**Full benchmark (60 file transfers):**

```bash
MODE=both REPS=5 ./scripts/run_experiments.sh
./scripts/analyze_results.sh
```

Generated results:

- Raw logs: `results/experiments/`
- Summary tables and graphs: `results/experiments/analysis/`

Published benchmark results are available in [docs/results/](docs/results/).

To manually stop the experiment environment:

```bash
./scripts/stop_all.sh
```

## Project Results

- 60/60 successful file transfers with SHA-256 verification.
- All four tested security attack probes rejected.
- TCP and UDP performance evaluated across six network scenarios.
