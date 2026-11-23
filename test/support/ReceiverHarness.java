package support;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.DatagramSocket;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

public class ReceiverHarness implements AutoCloseable {
    private final int port;
    private final Process process;
    private final List<String> logs = new CopyOnWriteArrayList<>();

    public ReceiverHarness(Path outDir, String passphrase) throws Exception {
        this.port = findFreeUdpPort();
        String javaBin = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        String mainClasses = Path.of(
            udp.UdpReceiver.class.getProtectionDomain().getCodeSource().getLocation().toURI()
    ).toString();
    String classpath = mainClasses + java.io.File.pathSeparator + System.getProperty("java.class.path");

        ProcessBuilder pb = new ProcessBuilder(
                javaBin, "-cp", classpath,
                "udp.UdpReceiver",
                String.valueOf(port),
                outDir.toAbsolutePath().toString(),
                passphrase
        );
        pb.redirectErrorStream(true);
        this.process = pb.start();

        Thread reader = new Thread(() -> {
            try (BufferedReader br = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                String line;
                while ((line = br.readLine()) != null) {
                    logs.add(line);
                }
            } catch (Exception ignored) { }
        }, "receiver-log-reader");
        reader.setDaemon(true);
        reader.start();

        if (!waitForLog("UDP server listening on port " + port, 5_000)) {
            close();
            throw new IllegalStateException("UdpReceiver did not start. Logs: " + logs);
        }
    }

    public int getPort() {
        return port;
    }

    public List<String> getLogs() {
        return logs;
    }

    public boolean waitForLog(String substring, long timeoutMs) throws InterruptedException {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            for (String line : logs) {
                if (line.contains(substring)) return true;
            }
            Thread.sleep(25);
        }
        return false;
    }

    private static int findFreeUdpPort() throws Exception {
        try (DatagramSocket s = new DatagramSocket(0)) {
            return s.getLocalPort();
        }
    }

    @Override
    public void close() {
        process.destroyForcibly();
        try {
            process.waitFor();
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
    }
}