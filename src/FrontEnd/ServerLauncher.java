
package FrontEnd;

import java.util.Scanner;
import util.Validation;
import udp.UdpReceiver;
import tcp.TcpReceiver;


public class ServerLauncher {

    public static void main(String[] args) {

        try (Scanner in = new Scanner(System.in)) {

            while (true) {

                clearScreen();

                System.out.println("==================================");
                System.out.println("       FILE TRANSFER SERVER");
                System.out.println("==================================");
                System.out.println("1. Start UDP Server");
                System.out.println("2. Start TCP Server");
                System.out.println("3. Exit");
                System.out.print("-> ");

                int choice;

                while (true) {
                    try {
                        choice = Integer.parseInt(in.nextLine().trim());

                        if (choice >= 1 && choice <= 3) {
                            break;
                        }

                        System.out.println("Please choose 1, 2, or 3.");
                        System.out.print("-> ");

                    } catch (NumberFormatException e) {
                        System.out.println("Invalid option. Enter a number.");
                        System.out.print("-> ");
                    }
                }

                if (choice == 3) {
                    System.out.println("Server shutting down.");
                    return;
                }

                clearScreen();

                int port;

                while (true) {
                    System.out.print("Server port (5000 by default, Enter to accept): ");

                    String portInput = in.nextLine().trim();

                    if (portInput.isEmpty()) {
                        port = 5000;
                        break;
                    }

                    try {
                        port = Integer.parseInt(portInput);

                        if (Validation.isGoodPort(port)) {
                            break;
                        }

                    } catch (NumberFormatException e) {
                        System.out.println("Invalid port. Please enter a number.");
                    }
                }

                String folder;

                while (true) {
                    System.out.print("Destination folder (received by default): ");

                    folder = in.nextLine().trim();

                    if (folder.isBlank()) {
                        folder = "received";
                    }

                    if (Validation.isGoodDirectory(folder)) {
                        break;
                    }
                }

                if (choice == 1) {

                    String passphrase;

                    while (true) {
                        System.out.print("Shared passphrase: ");
                        passphrase = in.nextLine();

                        if (!passphrase.isBlank()) {
                            break;
                        }

                        System.out.println("Passphrase cannot be empty. Try again.");
                    }

                    clearScreen();
                    System.out.println("Starting UDP server...");

                    try {
                        UdpReceiver server = UdpReceiver.start(port, folder, passphrase);
                        System.out.println("UDP server is running.");
                        System.out.println("Press Enter to stop the server.");
                        in.nextLine();

                        server.stop();

                    } catch (Exception e) {
                        System.out.println("UDP server error: " + e.getMessage());
                    }

                } else if (choice == 2) {

                    clearScreen();
                    System.out.println("Starting TCP server...");

                    try {
                        TcpReceiver server = TcpReceiver.start(port, folder);
                        System.out.println("TCP server is running.");
                        System.out.println("Press Enter to stop the server.");
                        in.nextLine();

                        server.stop();

                    } catch (Exception e) {
                        System.out.println("TCP server error: " + e.getMessage());
                    }

                }

                System.out.println("\nServer session ended. Returning to menu...");
                System.out.println("Press Enter to continue.");
                in.nextLine();
            }
        }
    }


    public static void clearScreen() {
        System.out.print("\033[H\033[2J");
        System.out.flush();
    }
}
