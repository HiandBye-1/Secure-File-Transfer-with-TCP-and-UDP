package tcp;

import java.nio.file.Paths;
import java.util.Scanner;
import util.ServerConfig;
public class TcpClient {
    public static void run(ServerConfig config, Scanner in) {
        System.out.println("TCP FILE TRANSFER (TLS 1.3)");
        System.out.println("Sending " + config.getFilePath() + " to " + config.getHost() + ":" + config.getPort());
        try {
            String summary = TcpSender.send(Paths.get(config.getFilePath()), config.getHost(), config.getPort());
            System.out.println("Transfer complete: " + summary);
        } catch (Exception e) {
            String reason = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            System.out.println("Transfer failed: " + reason);
        }
        System.out.println("Press enter to continue.");
        in.nextLine();
    }
}
