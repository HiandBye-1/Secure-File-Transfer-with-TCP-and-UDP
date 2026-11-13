# Secure-File-Transfer-with-TCP-and-UDP# Secure File Transfer

## Requirements
- Java JDK 25 or later
- Git

## Setup

1. Clone the repository:

```bash
git clone  https://github.com/HiandBye-1/Secure-File-Transfer-with-TCP-and-UDP.git 
cd Secure-File-Transfer-with-TCP-and-UDP
```

2. Compile the project:

```bash
javac -d out src/frontend/MainMenu.java src/util/*.java
```

3. Run the main menu:

```bash
java -cp out frontend.MainMenu
```

## Usage

1. Enter the server port.
2. Enter the file path you want to transfer.
3. Select TCP or UDP.
4. Follow the menu instructions.

**Note:** The current development setup uses `localhost` for testing on the same computer. TCP and UDP transfer functionality will be available as their implementations are integrated.
