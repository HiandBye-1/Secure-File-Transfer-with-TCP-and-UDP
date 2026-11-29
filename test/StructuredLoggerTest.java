import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import util.StructuredLogger;
import util.TransferRecord;

public class StructuredLoggerTest {

    @Test
    void writesValidJsonlSummaryAndDerivedMetrics(@TempDir Path tempDir) throws Exception {
        Path logFile = tempDir.resolve("nested/transfers.jsonl");
        StructuredLogger logger = new StructuredLogger(logFile);

        // 1,000,000 bytes in 1,000 ms => exactly 8.0000 Mbit/s; 1,100,000 wire bytes => 10.0000% overhead
        TransferRecord record = TransferRecord.builder("UDP", "CLIENT")
                .runId("run-1")
                .testCase("TC2")
                .networkProfile("wifi")
                .sessionId("42")
                .fileName("payload.bin")
                .fileSizeBytes(1_000_000L)
                .wireBytesSent(1_100_000L)
                .transferTimeMs(1_000L)
                .recoveryTimeMs(3_150L)
                .packetsSent(1050)
                .packetsRetransmitted(12)
                .status("SUCCESS")
                .sha256Expected("deadbeef")
                .sha256Actual("deadbeef")
                .hashMatch(true)
                .build();

        logger.logTransfer(record);

        List<String> lines = Files.readAllLines(logFile);
        assertEquals(1, lines.size());
        String json = lines.get(0);
        assertTrue(json.startsWith("{") && json.endsWith("}"));
        assertTrue(json.contains("\"record_type\":\"TRANSFER_SUMMARY\""));
        assertTrue(json.contains("\"protocol\":\"UDP\""));
        assertTrue(json.contains("\"extra_traffic_bytes\":100000"));
        assertTrue(json.contains("\"overhead_percent\":10.0000"));
        assertTrue(json.contains("\"useful_data_rate_mbps\":8.0000"));
        assertTrue(json.contains("\"recovery_time_ms\":3150"));
        assertTrue(json.contains("\"hash_match\":true"));
    }

    @Test
    void escapesSpecialCharactersAndHandlesZeroBoundaries(@TempDir Path tempDir) throws Exception {
        Path logFile = tempDir.resolve("events.jsonl");
        StructuredLogger logger = new StructuredLogger(logFile);

        TransferRecord zeroFile = TransferRecord.builder("TCP", "CLIENT")
                .fileName("odd\"name\\test.bin")
                .fileSizeBytes(0L)
                .wireBytesSent(64L)
                .transferTimeMs(0L)
                .status("FAILED_CLEANLY")
                .errorMessage("line1\nline2\t\"quoted\"")
                .build();

        logger.logTransfer(zeroFile);

        Map<String, Object> details = new LinkedHashMap<>();
        details.put("seq", 7);
        details.put("reason", "bad \"tag\"");
        logger.logEvent("UDP", "SERVER", "99", "TAMPERED_OR_AUTH_FAILED", details);

        List<String> lines = Files.readAllLines(logFile);
        assertEquals(2, lines.size());
        assertTrue(lines.get(0).contains("\"file_name\":\"odd\\\"name\\\\test.bin\""));
        assertTrue(lines.get(0).contains("\"error_message\":\"line1\\nline2\\t\\\"quoted\\\"\""));
        assertTrue(lines.get(0).contains("\"useful_data_rate_mbps\":0.0000"));
        assertTrue(lines.get(0).contains("\"overhead_percent\":0.0000"));
        assertTrue(lines.get(1).contains("\"event_type\":\"TAMPERED_OR_AUTH_FAILED\""));
        assertTrue(lines.get(1).contains("\"seq\":7"));
        assertTrue(lines.get(1).contains("\"reason\":\"bad \\\"tag\\\"\""));
    }

    @Test
    void concurrentLoggingProducesIntactJsonlLines(@TempDir Path tempDir) throws Exception {
        Path logFile = tempDir.resolve("concurrent.jsonl");
        StructuredLogger logger = new StructuredLogger(logFile);

        int threads = 4;
        int writesPerThread = 25;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch go = new CountDownLatch(1);

        try {
            List<Future<?>> futures = new java.util.ArrayList<>();
            for (int t = 0; t < threads; t++) {
                final int id = t;
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    go.await();
                    for (int i = 0; i < writesPerThread; i++) {
                        logger.logEvent("TCP", "SERVER", "s-" + id, "CHUNK_OK", Map.of("seq", i));
                    }
                    return null;
                }));
            }
            ready.await();
            go.countDown();
            for (Future<?> f : futures) {
                f.get();
            }
        } finally {
            pool.shutdownNow();
        }

        List<String> lines = Files.readAllLines(logFile);
        assertEquals(threads * writesPerThread, lines.size());
        for (String line : lines) {
            assertTrue(line.startsWith("{") && line.endsWith("}"), "Corrupted line: " + line);
        }
    }
}