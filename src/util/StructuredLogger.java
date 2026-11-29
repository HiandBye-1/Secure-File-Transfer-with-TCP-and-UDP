package util;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;

/**
 * Thread-safe, zero-dependency JSON Lines (.jsonl) logger for TCP, UDP, and comparison runs.
 *
 * Configure output path via constructor, -Dtransfer.log.file=<path>, or TRANSFER_LOG_FILE env var.
 */
public class StructuredLogger {
    public static final String DEFAULT_LOG_PATH = "results/logs/transfers.jsonl";

    private final Path logFile;
    private final Object writeLock = new Object();

    public StructuredLogger(Path logFile) {
        this.logFile = logFile;
    }

    /** Creates a logger using -Dtransfer.log.file, TRANSFER_LOG_FILE, or the default path. */
    public static StructuredLogger fromEnvironment() {
        String prop = System.getProperty("transfer.log.file");
        if (prop != null && !prop.isBlank()) {
            return new StructuredLogger(Paths.get(prop));
        }
        String env = System.getenv("TRANSFER_LOG_FILE");
        if (env != null && !env.isBlank()) {
            return new StructuredLogger(Paths.get(env));
        }
        return new StructuredLogger(Paths.get(DEFAULT_LOG_PATH));
    }

    public Path getLogFile() {
        return logFile;
    }

    /** Appends a single TRANSFER_SUMMARY JSON object line. */
    public void logTransfer(TransferRecord r) throws IOException {
        StringBuilder sb = new StringBuilder(512);
        sb.append('{');
        appendStr(sb, "record_type", "TRANSFER_SUMMARY", true);
        appendStr(sb, "timestamp_utc", r.timestampUtc, false);
        appendStr(sb, "run_id", r.runId, false);
        appendStr(sb, "test_case", r.testCase, false);
        appendStr(sb, "network_profile", r.networkProfile, false);
        appendStr(sb, "protocol", r.protocol, false);
        appendStr(sb, "role", r.role, false);
        appendStr(sb, "session_id", r.sessionId, false);
        appendStr(sb, "file_name", r.fileName, false);
        appendNum(sb, "file_size_bytes", r.fileSizeBytes);
        appendNum(sb, "wire_bytes_sent", r.wireBytesSent);
        appendNum(sb, "wire_bytes_received", r.wireBytesReceived);
        appendNum(sb, "extra_traffic_bytes", r.extraTrafficBytes());
        appendDouble(sb, "overhead_percent", r.overheadPercent());
        appendNum(sb, "transfer_time_ms", r.transferTimeMs);
        appendDouble(sb, "useful_data_rate_mbps", r.usefulDataRateMbps());
        appendNum(sb, "recovery_time_ms", r.recoveryTimeMs);
        appendNum(sb, "packets_sent", r.packetsSent);
        appendNum(sb, "packets_retransmitted", r.packetsRetransmitted);
        appendNum(sb, "duplicate_packets", r.duplicatePackets);
        appendNum(sb, "tampered_rejected", r.tamperedRejected);
        appendNum(sb, "replayed_rejected", r.replayedRejected);
        appendStr(sb, "status", r.status, false);
        appendStr(sb, "sha256_expected", r.sha256Expected, false);
        appendStr(sb, "sha256_actual", r.sha256Actual, false);
        appendBool(sb, "hash_match", r.hashMatch);
        appendStr(sb, "error_message", r.errorMessage, false);
        sb.append("}\n");

        appendLine(sb.toString());
    }

    /** Appends a single EVENT JSON object line (security rejections, duplicates, outages). */
    public void logEvent(String protocol, String role, String sessionId,
                         String eventType, Map<String, Object> details) throws IOException {
        StringBuilder sb = new StringBuilder(256);
        sb.append('{');
        appendStr(sb, "record_type", "EVENT", true);
        appendStr(sb, "timestamp_utc", Instant.now().toString(), false);
        appendStr(sb, "protocol", protocol, false);
        appendStr(sb, "role", role, false);
        appendStr(sb, "session_id", sessionId, false);
        appendStr(sb, "event_type", eventType, false);
        if (details != null) {
            for (Map.Entry<String, Object> entry : details.entrySet()) {
                appendDynamic(sb, entry.getKey(), entry.getValue());
            }
        }
        sb.append("}\n");

        appendLine(sb.toString());
    }

    /** Formats a SHA-256 byte array as lowercase hex for structured logs. */
    public static String toHex(byte[] bytes) {
        if (bytes == null) return "";
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(String.format(Locale.ROOT, "%02x", b));
        }
        return sb.toString();
    }

    private void appendLine(String line) throws IOException {
        synchronized (writeLock) {
            Path parent = logFile.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.writeString(
                    logFile,
                    line,
                    StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE,
                    StandardOpenOption.APPEND
            );
        }
    }

    private static void appendStr(StringBuilder sb, String key, String value, boolean first) {
        if (!first) sb.append(',');
        sb.append('"').append(escapeJson(key)).append("\":");
        if (value == null) {
            sb.append("null");
        } else {
            sb.append('"').append(escapeJson(value)).append('"');
        }
    }

    private static void appendNum(StringBuilder sb, String key, long value) {
        sb.append(",\"").append(escapeJson(key)).append("\":").append(value);
    }

    private static void appendDouble(StringBuilder sb, String key, double value) {
        double safe = (Double.isNaN(value) || Double.isInfinite(value)) ? 0.0 : value;
        sb.append(",\"").append(escapeJson(key)).append("\":")
                .append(String.format(Locale.ROOT, "%.4f", safe));
    }

    private static void appendBool(StringBuilder sb, String key, boolean value) {
        sb.append(",\"").append(escapeJson(key)).append("\":").append(value);
    }

    private static void appendDynamic(StringBuilder sb, String key, Object value) {
        if (value == null) {
            appendStr(sb, key, null, false);
        } else if (value instanceof Boolean b) {
            appendBool(sb, key, b);
        } else if (value instanceof Integer || value instanceof Long || value instanceof Short) {
            appendNum(sb, key, ((Number) value).longValue());
        } else if (value instanceof Double || value instanceof Float) {
            appendDouble(sb, key, ((Number) value).doubleValue());
        } else {
            appendStr(sb, key, value.toString(), false);
        }
    }

    static String escapeJson(String s) {
        StringBuilder out = new StringBuilder(s.length() + 8);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\b' -> out.append("\\b");
                case '\f' -> out.append("\\f");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 0x20) {
                        out.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        return out.toString();
    }
}