import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Random;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import support.ReceiverHarness;
import support.UdpFaultProxy;
import udp.UdpCrypto;
import udp.UdpSender;

public class UdpReliabilityTest {

    private static final String PASS = "reliable-pass";

    @Test
    void normalAndBoundaryBinaryTransfersMatchSha256(@TempDir Path tempDir) throws Exception {
        Path outDir = Files.createDirectory(tempDir.resolve("out"));
        int[] sizes = {0, 1, UdpCrypto.CHUNK_SIZE, UdpCrypto.CHUNK_SIZE + 1, 25_000};

        try (ReceiverHarness receiver = new ReceiverHarness(outDir, PASS)) {
            for (int size : sizes) {
                Path src = createRandomFile(tempDir.resolve("file_" + size + ".bin"), size, size + 1L);
                String summary = UdpSender.send(src, "127.0.0.1", receiver.getPort(), PASS);

                Path dst = outDir.resolve(src.getFileName());
                assertTrue(Files.exists(dst), "Missing file for size " + size);
                assertArrayEquals(sha256(src), sha256(dst), "SHA-256 mismatch for size " + size);
                assertTrue(summary.contains(size + " bytes"));
            }
        }
    }

    @Test
    void recoversFromDataLossAckLossDuplicateAndTamperedPacket(@TempDir Path tempDir) throws Exception {
        Path outDir = Files.createDirectory(tempDir.resolve("out"));
        Path src = createRandomFile(tempDir.resolve("lossy.bin"), 6_000, 42L);

        AtomicBoolean droppedData = new AtomicBoolean(false);
        AtomicBoolean droppedAck = new AtomicBoolean(false);
        AtomicBoolean tamperedOnce = new AtomicBoolean(false);

        UdpFaultProxy.Policy policy = (fromClient, count, data, forward) -> {
            if (fromClient && count == 2 && droppedData.compareAndSet(false, true)) {
                return; // drop first DATA packet once
            }
            if (!fromClient && count == 3 && droppedAck.compareAndSet(false, true)) {
                return; // drop an ACK once -> forces sender retransmit + receiver deduplication
            }
            if (fromClient && count == 5 && tamperedOnce.compareAndSet(false, true)) {
                byte[] bad = data.clone();
                bad[bad.length - 1] ^= 0xFF; // tamper ciphertext once -> receiver drops, sender retries
                forward.send(bad);
                return;
            }
            if (fromClient && count == 4) {
                forward.send(data); // deliver duplicate copy immediately
                forward.send(data);
                return;
            }
            forward.send(data);
        };

        try (ReceiverHarness receiver = new ReceiverHarness(outDir, PASS);
             UdpFaultProxy proxy = new UdpFaultProxy(receiver.getPort(), policy)) {

            String summary = UdpSender.send(src, "127.0.0.1", proxy.getPort(), PASS);
            Path dst = outDir.resolve("lossy.bin");

            assertArrayEquals(sha256(src), sha256(dst));
            assertFalse(summary.contains("0 retransmissions"), "Expected retransmissions: " + summary);
            assertTrue(receiver.waitForLog("Dropped a packet that failed authentication", 2_000));
            assertTrue(receiver.waitForLog("Duplicate packet", 2_000));
        }
    }

    @Test
    void recoversFromThreeSecondInterruptionMidTransfer(@TempDir Path tempDir) throws Exception {
        Path outDir = Files.createDirectory(tempDir.resolve("out"));
        Path src = createRandomFile(tempDir.resolve("outage.bin"), 5_000, 99L);

        // 3,000 ms outage starting at client packet #3 (recovers within MAX_TRIES=10 * 500ms)
        UdpFaultProxy.Policy policy = UdpFaultProxy.outagePolicy(3, 3_000L);

        try (ReceiverHarness receiver = new ReceiverHarness(outDir, PASS);
             UdpFaultProxy proxy = new UdpFaultProxy(receiver.getPort(), policy)) {

            long start = System.currentTimeMillis();
            String summary = UdpSender.send(src, "127.0.0.1", proxy.getPort(), PASS);
            long elapsed = System.currentTimeMillis() - start;

            assertArrayEquals(sha256(src), sha256(outDir.resolve("outage.bin")));
            assertTrue(elapsed >= 2_900L, "Expected transfer to span 3s outage, was " + elapsed + " ms");
            assertFalse(summary.contains("0 retransmissions"));
        }
    }

    @Test
    void stopsCleanlyWhenReceiverIsUnreachable(@TempDir Path tempDir) throws Exception {
        Path outDir = Files.createDirectory(tempDir.resolve("out"));
        Path src = createRandomFile(tempDir.resolve("fail.bin"), 3_000, 7L);

        // Allow START, then blackhole permanently (takes ~5s for 10 retries * 500ms)
        UdpFaultProxy.Policy permanentCut = (fromClient, count, data, forward) -> {
            if (fromClient && count == 1) {
                forward.send(data);
            }
        };

        try (ReceiverHarness receiver = new ReceiverHarness(outDir, PASS);
             UdpFaultProxy proxy = new UdpFaultProxy(receiver.getPort(), permanentCut)) {

            IOException ex = assertThrows(IOException.class,
                    () -> UdpSender.send(src, "127.0.0.1", proxy.getPort(), PASS));
            assertTrue(ex.getMessage().contains("no ACK for packet"));
            assertFalse(Files.exists(outDir.resolve("fail.bin")));
        }
    }

    private static Path createRandomFile(Path path, int size, long seed) throws Exception {
        byte[] data = new byte[size];
        new Random(seed).nextBytes(data);
        return Files.write(path, data);
    }

    private static byte[] sha256(Path file) throws Exception {
        return MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file));
    }
}