
package FrontEnd;

import java.util.Scanner;
import util.Validation;
import util.ServerConfig;
import udp.UdpClient;

public class MainMenu {

    public static void main(String[] args) {
        ServerConfig config = new ServerConfig();

        try (Scanner in = new Scanner(System.in)) {

            boolean running = true;

            while (running) {

                clearScreen();

                System.out.println("==================================");
                System.out.println("       SECURE FILE TRANSFER");
                System.out.println("==================================");
                System.out.println("Server Configuration");
                System.out.println("--------------------");
                System.out.println("Default host: localhost");
                System.out.print("Enter server host/IP (Enter for localhost, exit to quit): ");

                String host = in.nextLine().trim();

                if (host.equalsIgnoreCase("exit")) {
                    break;
                }

                if (!host.isEmpty()) {
                    config.setHost(host);
                } else {
                    config.setHost("localhost");
                }


                boolean portConfigured = false;

                while (!portConfigured) {

                    clearScreen();

                    System.out.println("==================================");
                    System.out.println("       SECURE FILE TRANSFER");
                    System.out.println("==================================");
                    System.out.println("Server Configuration");
                    System.out.println("--------------------");
                    System.out.println("Host:      " + config.getHost());
                    System.out.println("Port:      Not Set");
                    System.out.println("File Path: Not Set");
                    System.out.println("--------------------");
                    System.out.println("Enter server port (type 'exit' to go back): ");
                    System.out.print("-> ");

                    String answer = in.nextLine().trim();

                    if (answer.equalsIgnoreCase("exit")) {
                        break;
                    }

                    try {
                        int port = Integer.parseInt(answer);

                        if (Validation.isGoodPort(port)) {
                            config.setPort(port);
                            portConfigured = true;
                        } else {
                            System.out.println("Press enter to continue.");
                            in.nextLine();
                        }

                    } catch (NumberFormatException e) {
                        System.out.println("Please enter a valid port number.");
                        System.out.println("Press enter to continue.");
                        in.nextLine();
                    }
                }

                if (!portConfigured) {
                    continue;
                }


                if (!secondPage(config, in)) {
                    continue;
                }

                if (!page3(config, in)) {
                    continue;
                }
            }

        }

        System.out.println("Program shutting down.");
    }


    public static boolean secondPage(ServerConfig config, Scanner in) {

        while (true) {

            clearScreen();

            System.out.println("==================================");
            System.out.println("       SECURE FILE TRANSFER");
            System.out.println("==================================");
            System.out.println("Server Configuration");
            System.out.println("--------------------");
            System.out.println("Host:      " + config.getHost());
            System.out.println("Port:      " + config.getPort());
            System.out.println("File Path: Not Set");
            System.out.println("--------------------");
            System.out.println("What file path would you like to use? (absolute path)");
            System.out.println("Type 'exit' to go back.");
            System.out.print("-> ");

            String filePath = in.nextLine().trim();

            if (filePath.equalsIgnoreCase("exit")) {
                return false;
            }

            if (Validation.isGoodFilePath(filePath)) {
                config.setFilePath(filePath);
                return true;
            }

            System.out.println("Press enter to continue.");
            in.nextLine();
        }
    }


    public static boolean page3(ServerConfig config, Scanner in) {

        while (true) {

            clearScreen();

            System.out.println("==================================");
            System.out.println("       SECURE FILE TRANSFER");
            System.out.println("==================================");
            System.out.println("Server Configuration");
            System.out.println("--------------------");
            System.out.println("Host:      " + config.getHost());
            System.out.println("Port:      " + config.getPort());
            System.out.println("File Path: " + config.getFilePath());
            System.out.println("--------------------");
            System.out.println("Choose an option:");
            System.out.println("1. UDP file transfer");
            System.out.println("2. TCP file transfer");
            System.out.println("3. Exit");
            System.out.print("-> ");

            try {

                String option = in.nextLine().trim();

                if (option.equalsIgnoreCase("exit")) {
                    return false;
                }

                int choice = Integer.parseInt(option);

                System.out.println();

                switch (choice) {

                    case 1:
                        clearScreen();
                        UdpClient.run(config, in);
                        break;

                    case 2:
                        clearScreen();
                        // TCP CLIENT ENTRY POINT
                        // USE SERVERCONFIG FOR HOST AND PORT
                        break;

                    case 3:
                        return false;

                    default:
                        System.out.println("Please enter a number between 1 and 3.");
                        System.out.println("Press enter to continue.");
                        in.nextLine();
                }

            } catch (NumberFormatException e) {

                System.out.println("Please enter a number as an option.");
                System.out.println("Press enter to continue.");
                in.nextLine();
            }
        }
    }


    public static void clearScreen() {
        System.out.print("\033[H\033[2J");
        System.out.flush();
    }
}
