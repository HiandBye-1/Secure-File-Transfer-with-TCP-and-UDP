package udp;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetSocketAddress;
import java.net.SocketTimeoutException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;

import util.StructuredLogger;
import util.TransferRecord;

/**
 * Sends a file over UDP using stop-and-wait: send one numbered packet, wait
 * for its ACK, and resend it if no ACK arrives before the timeout.
 *
 * Packets: START (seq 0) with time, size and name; DATA (seq 1..n) with file
 * bytes; END (seq n+1) with the file's SHA-256 so the receiver can verify it.
 */
public class UdpSender {
    private static final int TIMEOUT_MS = 500;
    private static final int MAX_TRIES = 10;

    private final DatagramSocket socket;
    private final InetSocketAddress server;
    private final UdpCrypto crypto;
    private final long sessionId = new SecureRandom().nextLong();
    private int retransmissions = 0;
    private final StructuredLogger logger = StructuredLogger.fromEnvironment();
    private long wireBytesSent = 0;
    private long wireBytesReceived = 0;
    private int packetsSent = 0;
    private int packetsRetransmitted = 0;
    private long outageStartMs = 0;
    private long maxRecoveryTimeMs = 0;

    private UdpSender(DatagramSocket socket, InetSocketAddress server, UdpCrypto crypto) {
        this.socket = socket;
        this.server = server;
        this.crypto = crypto;
    }

    /** Sends the file and returns a short summary. Throws if the transfer fails. */
    public static String send(Path file, String host, int port, String passphrase) throws Exception {
        try (DatagramSocket socket = new DatagramSocket()) {
            socket.setSoTimeout(TIMEOUT_MS);
            UdpSender sender = new UdpSender(socket, new InetSocketAddress(host, port), new UdpCrypto(passphrase));
            return sender.sendFile(file);
        }
    }

    private String sendFile(Path file) throws Exception {
        long start = System.currentTimeMillis();
        long fileSize = 0L;
        String expectedHashHex = "";

        try {
            
        byte[] content = Files.readAllBytes(file);
        fileSize = content.length;
        byte[] name = file.getFileName().toString().getBytes(StandardCharsets.UTF_8);

        // START: timestamp lets the receiver reject an old recorded session
        byte[] startData = ByteBuffer.allocate(16 + name.length)
                .putLong(System.currentTimeMillis()).putLong(content.length).put(name).array();
        sendAndWait(UdpCrypto.START, 0, startData);

        // DATA
        int seq = 1;
        for (int offset = 0; offset < content.length; offset += UdpCrypto.CHUNK_SIZE) {
            int end = Math.min(offset + UdpCrypto.CHUNK_SIZE, content.length);
            sendAndWait(UdpCrypto.DATA, seq++, Arrays.copyOfRange(content, offset, end));
        }

        // END
        byte[] hash = MessageDigest.getInstance("SHA-256").digest(content);
        expectedHashHex = StructuredLogger.toHex(hash);
        sendAndWait(UdpCrypto.END, seq, hash);

        long ms = System.currentTimeMillis() - start;
            safeLogTransfer(logger, TransferRecord.builder("UDP", "CLIENT")
                    .sessionId(String.valueOf(sessionId))
                    .fileName(file.getFileName().toString())
                    .fileSizeBytes(fileSize)
                    .wireBytesSent(wireBytesSent)
                    .wireBytesReceived(wireBytesReceived)
                    .transferTimeMs(ms)
                    .recoveryTimeMs(maxRecoveryTimeMs)
                    .packetsSent(packetsSent)
                    .packetsRetransmitted(packetsRetransmitted)
                    .status("SUCCESS")
                    .sha256Expected(expectedHashHex)
                    .sha256Actual(expectedHashHex)
                    .hashMatch(true)
                    .build());

            return content.length + " bytes in " + ms + " ms, " + retransmissions + " retransmissions";
        } catch (Exception e) {
            long ms = System.currentTimeMillis() - start;
            safeLogTransfer(logger, TransferRecord.builder("UDP", "CLIENT")
                    .sessionId(String.valueOf(sessionId))
                    .fileName(file.getFileName().toString())
                    .fileSizeBytes(fileSize)
                    .wireBytesSent(wireBytesSent)
                    .wireBytesReceived(wireBytesReceived)
                    .transferTimeMs(ms)
                    .recoveryTimeMs(maxRecoveryTimeMs)
                    .packetsSent(packetsSent)
                    .packetsRetransmitted(packetsRetransmitted)
                    .status("FAILED_CLEANLY")
                    .sha256Expected(expectedHashHex)
                    .hashMatch(false)
                    .errorMessage(e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName())
                    .build());
            throw e;
        }
    }

    /** Sends one packet and blocks until it is ACKed, resending on timeout. */
    private void sendAndWait(byte type, int seq, byte[] data) throws Exception {
        byte[] buf = new byte[2048];
        for (int attempt = 1; attempt <= MAX_TRIES; attempt++) {
            byte[] out = crypto.encrypt(sessionId, type, seq, data);   // fresh IV each time
            socket.send(new DatagramPacket(out, out.length, server));
            packetsSent++;
            wireBytesSent += out.length;
            if (attempt > 1) {
                packetsRetransmitted++;
            }
            try {
                while (true) {
                    DatagramPacket in = new DatagramPacket(buf, buf.length);
                    socket.receive(in);
                    wireBytesReceived += in.getLength();
                    UdpCrypto.Packet ack = crypto.decrypt(in.getData(), in.getLength());
                    if (ack == null || ack.sessionId != sessionId || ack.type != UdpCrypto.ACK) continue;
                    if (ack.seq == seq) {
                        if (type == UdpCrypto.END && ack.data.length > 0 && ack.data[0] != 0) {
                            throw new IOException("receiver reported a SHA-256 mismatch");
                        }
                        if (outageStartMs > 0) {
                            maxRecoveryTimeMs = Math.max(maxRecoveryTimeMs, System.currentTimeMillis() - outageStartMs);
                            outageStartMs = 0;
                        }
                        return;
                    }
                    // ACK for an older packet (late or duplicate): keep waiting
                }
            } catch (SocketTimeoutException e) {
                if (outageStartMs == 0) {
                    outageStartMs = System.currentTimeMillis();
                }
                retransmissions++;
            }
        }
        throw new IOException("no ACK for packet " + seq + " after " + MAX_TRIES
                + " tries; the server may be down or the passphrase may be wrong");
    }
    private static void safeLogTransfer(StructuredLogger logger, TransferRecord record) {
        try {
            logger.logTransfer(record);
        } catch (IOException logErr) {
            System.err.println("StructuredLogger warning: " + logErr.getMessage());
        }
    }
}