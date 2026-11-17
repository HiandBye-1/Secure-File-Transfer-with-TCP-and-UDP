package udp;

import java.nio.file.Paths;
import java.util.Scanner;
import util.ServerConfig;

/** Entry point the main menu calls for option 1 (UDP file transfer). */
public class UdpClient {
    public static void run(ServerConfig config, Scanner in) {
        System.out.println("UDP FILE TRANSFER");
        System.out.println("Sending " + config.getFilePath() + " to " + config.getHost() + ":" + config.getPort());
        System.out.print("Shared passphrase -> ");
        in.nextLine();                         // clear the newline left by nextInt()
        String passphrase = in.nextLine();
        try {
            String summary = UdpSender.send(Paths.get(config.getFilePath()), config.getHost(), config.getPort(), passphrase);
            System.out.println("Transfer complete: " + summary);
        } catch (Exception e) {
            System.out.println("Transfer failed: " + e.getMessage());
        }
        System.out.println("Press enter to continue.");
        in.nextLine();
    }
}
