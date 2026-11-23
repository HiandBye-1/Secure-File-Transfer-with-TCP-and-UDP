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

**Note:** TCP and UDP integration is still in progress.
- UDP implementation and frontend integration: In testing.
- TCP implementation and integration: In progress.
- Automated testing and network performance evaluation: Pending.
