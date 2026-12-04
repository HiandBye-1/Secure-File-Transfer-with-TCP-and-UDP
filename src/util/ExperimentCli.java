package util;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Random;
import tcp.TcpReceiver;
import tcp.TcpSender;
import tcp.TcpTls;
import udp.UdpCrypto;
import udp.UdpSender;

/**
 * Non-interactive CLI entry point for automated tc netem experiments.
 * Subcommands:
 *   gen-file <path> <sizeBytes> <seed>
 *   udp-send <host> <port> <filePath> <passphrase>
 *   tcp-server <port> <recvDir> <certOut>
 *   tcp-send <host> <port> <filePath> <certPath>
 *   security-probe <host> <port> <passphrase>
 *   tcp-security-probe <host> <port> <filePath> <wrongCertPath>
 */
public class ExperimentCli {

    public static void main(String[] args) throws Exception {
        Runtime.getRuntime().addShutdownHook(new Thread(() ->
                System.err.println("[ExperimentCli] Shutdown signal received; halting traffic.")));

        if (args.length < 1) {
            printUsage();
            System.exit(2);
        }

        switch (args[0]) {
            case "gen-file" -> {
                if (args.length != 4) {
                    printUsage();
                    System.exit(2);
                }
                generateFile(Paths.get(args[1]), Integer.parseInt(args[2]), Long.parseLong(args[3]));
            }
            case "udp-send" -> {
                if (args.length != 5) {
                    printUsage();
                    System.exit(2);
                }
                String summary = UdpSender.send(Paths.get(args[3]), args[1], Integer.parseInt(args[2]), args[4]);
                System.out.println("UDP_OK: " + summary);
            }
            case "tcp-server" -> runTcpServer(args);
            case "tcp-send" -> runTcpSend(args);
            case "security-probe" -> {
                if (args.length != 4) {
                    printUsage();
                    System.exit(2);
                }
                runSecurityProbe(args[1], Integer.parseInt(args[2]), args[3]);
            }
            case "tcp-security-probe" -> runTcpSecurityProbe(args);
            default -> {
                System.err.println("Unknown command: " + args[0]);
                printUsage();
                System.exit(2);
            }
        }
    }

    private static void generateFile(Path path, int sizeBytes, long seed) throws Exception {
        Path parent = path.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        byte[] data = new byte[sizeBytes];
        new Random(seed).nextBytes(data);
        Files.write(path, data);
        System.out.println("Generated " + sizeBytes + " bytes at " + path + " (seed=" + seed + ")");
    }

    /** Sends one tampered packet, one stale START replay, and one unknown-session DATA replay. */
    private static void runSecurityProbe(String host, int port, String passphrase) throws Exception {
        UdpCrypto crypto = new UdpCrypto(passphrase);
        InetAddress addr = InetAddress.getByName(host);

        try (DatagramSocket sock = new DatagramSocket()) {
            // 1. Tampered ciphertext/GCM tag
            byte[] tampered = crypto.encrypt(9001L, UdpCrypto.DATA, 1, "tamper-test".getBytes(StandardCharsets.UTF_8));
            tampered[tampered.length - 1] ^= 0x01;
            sock.send(new DatagramPacket(tampered, tampered.length, addr, port));

            // 2. Stale START packet (> 30s old)
            byte[] name = "replayed.bin".getBytes(StandardCharsets.UTF_8);
            byte[] stalePayload = ByteBuffer.allocate(16 + name.length)
                    .putLong(System.currentTimeMillis() - 60_000L)
                    .putLong(16L)
                    .put(name)
                    .array();
            byte[] staleStart = crypto.encrypt(9002L, UdpCrypto.START, 0, stalePayload);
            sock.send(new DatagramPacket(staleStart, staleStart.length, addr, port));

            // 3. DATA packet for an unknown session
            byte[] unknownSession = crypto.encrypt(9003L, UdpCrypto.DATA, 1, new byte[] {1, 2, 3, 4});
            sock.send(new DatagramPacket(unknownSession, unknownSession.length, addr, port));
        }

        // Brief pause so the receiver thread finishes flushing structured events
        Thread.sleep(500);
        System.out.println("SECURITY_PROBE_SENT: tampered=1 stale_start=1 unknown_session=1");
    }

    private static void runTcpServer(String[] args) throws Exception {
        if (args.length < 4) {
            throw new IllegalArgumentException("usage: tcp-server <port> <recvDir> <certOut>");
        }
        int port = Integer.parseInt(args[1]);
        Path recvDir = Paths.get(args[2]);
        Path certOut = Paths.get(args[3]);
        TcpReceiver server = TcpReceiver.start(port, recvDir, certOut);
        Runtime.getRuntime().addShutdownHook(new Thread(server::stop));
        Thread.currentThread().join();
    }

    private static void runTcpSend(String[] args) throws Exception {
        if (args.length < 5) {
            throw new IllegalArgumentException("usage: tcp-send <host> <port> <filePath> <certPath>");
        }
        String host = args[1];
        int port = Integer.parseInt(args[2]);
        Path file = Paths.get(args[3]);
        Path cert = Paths.get(args[4]);
        String summary = TcpSender.send(file, host, port, cert);
        System.out.println("TCP_OK: " + summary);
    }

    private static void runTcpSecurityProbe(String[] args) throws Exception {
        if (args.length < 5) {
            throw new IllegalArgumentException("usage: tcp-security-probe <host> <port> <filePath> <wrongCertPath>");
        }
        String host = args[1];
        int port = Integer.parseInt(args[2]);
        Path file = Paths.get(args[3]);
        Path wrongCert = Paths.get(args[4]);

        // Generate a mismatched self-signed certificate so TLS verification must reject the server
        TcpTls.forServer(wrongCert);
        try {
            TcpSender.send(file, host, port, wrongCert);
            throw new IllegalStateException("Expected TLS untrusted certificate rejection, but transfer succeeded");
        } catch (IOException expected) {
            System.out.println("TCP_SECURITY_PROBE_REJECTED: " + expected.getMessage());
        }
    }

    private static void printUsage() {
        System.err.println("Usage:");
        System.err.println("  java -cp out util.ExperimentCli gen-file <path> <sizeBytes> <seed>");
        System.err.println("  java -cp out util.ExperimentCli udp-send <host> <port> <filePath> <passphrase>");
        System.err.println("  java -cp out util.ExperimentCli tcp-server <port> <recvDir> <certOut>");
        System.err.println("  java -cp out util.ExperimentCli tcp-send <host> <port> <filePath> <certPath>");
        System.err.println("  java -cp out util.ExperimentCli security-probe <host> <port> <passphrase>");
        System.err.println("  java -cp out util.ExperimentCli tcp-security-probe <host> <port> <filePath> <wrongCertPath>");
    }
}