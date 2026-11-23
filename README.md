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

```bash
javac -d out src/frontend/*.java src/util/*.java src/udp/*.java src/tcp/*.java src/protocol/*.java src/security/*.java
```

## Running

Start the server in Terminal 1:

```bash
java -cp out frontend.ServerLauncher
```

Start the client in Terminal 2:

```bash
java -cp out frontend.MainMenu
```

## Usage
- Select TCP or UDP.
- Default port: `5000`.
- Default destination folder: `received`.
- UDP requires the same passphrase on both client and server.
- Use `localhost` for local testing.

## Running Automated Tests

Run the JUnit 5 test suite (UDP security, UDP reliability/fault injection, protocol models, and input validation) from the repository root:

```bash
chmod +x scripts/run_tests.sh
./scripts/run_tests.sh

**Note:** TCP and UDP integration is still in progress.