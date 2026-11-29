package util;

import java.time.Instant;

/**
 * Immutable summary record for a single TCP, UDP, or comparison-library transfer run.
 */
public class TransferRecord {
    public final String timestampUtc;
    public final String runId;
    public final String testCase;
    public final String networkProfile;
    public final String protocol;         // "UDP", "TCP", "QUIC"
    public final String role;             // "CLIENT", "SERVER"
    public final String sessionId;
    public final String fileName;
    public final long fileSizeBytes;
    public final long wireBytesSent;
    public final long wireBytesReceived;
    public final long transferTimeMs;
    public final long recoveryTimeMs;
    public final int packetsSent;
    public final int packetsRetransmitted;
    public final int duplicatePackets;
    public final int tamperedRejected;
    public final int replayedRejected;
    public final String status;           // "SUCCESS", "FAILED_CLEANLY", "ABORTED"
    public final String sha256Expected;
    public final String sha256Actual;
    public final boolean hashMatch;
    public final String errorMessage;

    private TransferRecord(Builder b) {
        this.timestampUtc = b.timestampUtc != null ? b.timestampUtc : Instant.now().toString();
        this.runId = b.runId;
        this.testCase = b.testCase;
        this.networkProfile = b.networkProfile;
        this.protocol = b.protocol;
        this.role = b.role;
        this.sessionId = b.sessionId;
        this.fileName = b.fileName;
        this.fileSizeBytes = b.fileSizeBytes;
        this.wireBytesSent = b.wireBytesSent;
        this.wireBytesReceived = b.wireBytesReceived;
        this.transferTimeMs = b.transferTimeMs;
        this.recoveryTimeMs = b.recoveryTimeMs;
        this.packetsSent = b.packetsSent;
        this.packetsRetransmitted = b.packetsRetransmitted;
        this.duplicatePackets = b.duplicatePackets;
        this.tamperedRejected = b.tamperedRejected;
        this.replayedRejected = b.replayedRejected;
        this.status = b.status;
        this.sha256Expected = b.sha256Expected;
        this.sha256Actual = b.sha256Actual;
        this.hashMatch = b.hashMatch;
        this.errorMessage = b.errorMessage;
    }

    /** Useful data rate (goodput) in Mbit/s. Returns 0.0 if transfer failed or time <= 0. */
    public double usefulDataRateMbps() {
        if (!"SUCCESS".equals(status) || transferTimeMs <= 0 || fileSizeBytes <= 0) {
            return 0.0;
        }
        return (fileSizeBytes * 8.0) / (transferTimeMs * 1_000.0);
    }

    /** Extra bytes sent beyond raw file payload (headers, crypto tags, retransmissions). */
    public long extraTrafficBytes() {
        return Math.max(0L, wireBytesSent - fileSizeBytes);
    }

    /** Extra traffic overhead as a percentage of payload size. */
    public double overheadPercent() {
        if (fileSizeBytes <= 0 || wireBytesSent <= fileSizeBytes) {
            return 0.0;
        }
        return ((wireBytesSent - fileSizeBytes) * 100.0) / fileSizeBytes;
    }

    public static Builder builder(String protocol, String role) {
        return new Builder(protocol, role);
    }

    public static class Builder {
        private String timestampUtc;
        private String runId = System.getProperty("transfer.run.id", "local");
        private String testCase = System.getProperty("transfer.test.case", "manual");
        private String networkProfile = System.getProperty("transfer.net.profile", "loopback");
        private final String protocol;
        private final String role;
        private String sessionId = "";
        private String fileName = "";
        private long fileSizeBytes;
        private long wireBytesSent;
        private long wireBytesReceived;
        private long transferTimeMs;
        private long recoveryTimeMs;
        private int packetsSent;
        private int packetsRetransmitted;
        private int duplicatePackets;
        private int tamperedRejected;
        private int replayedRejected;
        private String status = "SUCCESS";
        private String sha256Expected = "";
        private String sha256Actual = "";
        private boolean hashMatch;
        private String errorMessage = "";

        private Builder(String protocol, String role) {
            this.protocol = protocol;
            this.role = role;
        }

        public Builder timestampUtc(String v) { this.timestampUtc = v; return this; }
        public Builder runId(String v) { this.runId = v; return this; }
        public Builder testCase(String v) { this.testCase = v; return this; }
        public Builder networkProfile(String v) { this.networkProfile = v; return this; }
        public Builder sessionId(String v) { this.sessionId = v; return this; }
        public Builder fileName(String v) { this.fileName = v; return this; }
        public Builder fileSizeBytes(long v) { this.fileSizeBytes = v; return this; }
        public Builder wireBytesSent(long v) { this.wireBytesSent = v; return this; }
        public Builder wireBytesReceived(long v) { this.wireBytesReceived = v; return this; }
        public Builder transferTimeMs(long v) { this.transferTimeMs = v; return this; }
        public Builder recoveryTimeMs(long v) { this.recoveryTimeMs = v; return this; }
        public Builder packetsSent(int v) { this.packetsSent = v; return this; }
        public Builder packetsRetransmitted(int v) { this.packetsRetransmitted = v; return this; }
        public Builder duplicatePackets(int v) { this.duplicatePackets = v; return this; }
        public Builder tamperedRejected(int v) { this.tamperedRejected = v; return this; }
        public Builder replayedRejected(int v) { this.replayedRejected = v; return this; }
        public Builder status(String v) { this.status = v; return this; }
        public Builder sha256Expected(String v) { this.sha256Expected = v; return this; }
        public Builder sha256Actual(String v) { this.sha256Actual = v; return this; }
        public Builder hashMatch(boolean v) { this.hashMatch = v; return this; }
        public Builder errorMessage(String v) { this.errorMessage = v; return this; }

        public TransferRecord build() {
            return new TransferRecord(this);
        }
    }
}