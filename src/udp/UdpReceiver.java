package udp;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.SocketAddress;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.util.BitSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;

import util.StructuredLogger;
import util.TransferRecord;

/**
 * UDP server. Receives files from any number of clients at the same time and
 * saves them to a folder.
 *
 *   UdpReceiver server = UdpReceiver.start(port, folder, passphrase);   // runs in the background
 *   server.stop();
 *
 * or from the command line:  java -cp out udp.UdpReceiver <port> <folder> <passphrase>
 *
 * Each client transfer is a session, identified by the random session id in
 * every packet. Chunks are written at their own position in a temporary
 * ".part" file, so they can arrive in any order. The file is only kept once
 * every chunk has arrived and its SHA-256 matches; otherwise it is deleted.
 */
public class UdpReceiver {
    private static final long MAX_START_AGE_MS = 30_000;   // older START packets are replays
    private static final long IDLE_TIMEOUT_MS = 30_000;    // silent this long = interrupted transfer
    private static final long LINGER_MS = 10_000;          // keep finished sessions to re-ACK a late END

    /** State of one client's transfer. */
    private static class Session {
        long sessionId;
        String fileName;
        long fileSize;
        Path partFile;
        RandomAccessFile out;
        int totalChunks;
        BitSet received;
        byte endStatus = -1;   // -1 = not finished, 0 = saved, 1 = hash mismatch
        long lastActive;
        long transferStartMs;
        long wireBytesReceived;
        long wireBytesSent;
        int duplicatePackets;
    }

    private final DatagramSocket socket;
    private final Path folder;
    private final UdpCrypto crypto;
    private final Map<Long, Session> sessions = new HashMap<>();
    private final Set<Long> finishedSessions = new HashSet<>();   // ids that may never start again
    private final StructuredLogger logger = StructuredLogger.fromEnvironment();
    private int tamperedRejected = 0;
    private int replayedRejected = 0;

    private UdpReceiver(int port, Path folder, String passphrase) throws Exception {
        this.socket = new DatagramSocket(port);
        this.folder = Files.createDirectories(folder);
        this.crypto = new UdpCrypto(passphrase);
    }

    /** Starts the server on a background thread and returns immediately. */
    public static UdpReceiver start(int port, String folder, String passphrase) throws Exception {
        UdpReceiver server = new UdpReceiver(port, Paths.get(folder), passphrase);
        Thread thread = new Thread(server::run, "udp-receiver");
        thread.setDaemon(true);
        thread.start();
        System.out.println("UDP server listening on port " + port);
        return server;
    }

    /** Stops the server. Unfinished transfers are discarded. */
    public void stop() {
        socket.close();
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 3) {
            System.out.println("usage: java -cp out udp.UdpReceiver <port> <folder> <passphrase>");
            return;
        }
        start(Integer.parseInt(args[0]), args[1], args[2]);
        Thread.currentThread().join();   // keep running until Ctrl+C
    }

    // One thread handles every packet, so sessions never need locking.
    private void run() {
        byte[] buf = new byte[2048];
        try {
            socket.setSoTimeout(1000);   // wake up every second to check for dead sessions
            while (!socket.isClosed()) {
                try {
                    DatagramPacket in = new DatagramPacket(buf, buf.length);
                    socket.receive(in);
                    handle(in);
                } catch (SocketTimeoutException e) {
                    // no packet this second
                } catch (Exception e) {
                    if (socket.isClosed()) break;
                    System.out.println("Error handling a packet: " + e.getMessage());
                }
                dropIdleSessions();
            }
        } catch (SocketException e) {
            // could not set the timeout; socket already closed
        } finally {
            for (Session s : sessions.values()) discard(s);
            sessions.clear();
            System.out.println("UDP server stopped");
        }
    }

    private void handle(DatagramPacket in) throws Exception {
        SocketAddress client = in.getSocketAddress();
        UdpCrypto.Packet p = crypto.decrypt(in.getData(), in.getLength());
        if (p == null) {
            System.out.println("Dropped a packet that failed authentication (tampered or wrong key)");
            tamperedRejected++;
            safeLogEvent(logger, "UDP", "SERVER", "",
            "TAMPERED_OR_AUTH_FAILED", Map.of("bytes", in.getLength()));  
            return;
        }

        Session s = sessions.get(p.sessionId);
        if (s == null) {
            if (p.type != UdpCrypto.START) {
                System.out.println("Dropped a packet from an unknown session (replay or expired)");
                replayedRejected++;
                safeLogEvent(logger, "UDP", "SERVER", String.valueOf(p.sessionId),
                "UNKNOWN_SESSION_REPLAY_REJECTED", Map.of("seq", p.seq));
                return;
            }
            s = startSession(p, client);
            if (s == null) return;
        }
        s.lastActive = System.currentTimeMillis();
        s.wireBytesReceived += in.getLength();

        byte status = 0;
        if (p.type == UdpCrypto.DATA) {
            int index = p.seq - 1;   // DATA packets are numbered 1..n
            if (index < 0 || index >= s.totalChunks || s.out == null) return;
            if (s.received.get(index)) {
                System.out.println("Duplicate packet " + p.seq + " ignored");
                s.duplicatePackets++;
                safeLogEvent(logger, "UDP", "SERVER", String.valueOf(s.sessionId),
                "DUPLICATE_PACKET_IGNORED", Map.of("seq", p.seq));

            } else {
                s.out.seek((long) index * UdpCrypto.CHUNK_SIZE);   // its own place in the file
                s.out.write(p.data);
                s.received.set(index);
            }
        } else if (p.type == UdpCrypto.END) {
            if (s.endStatus < 0) {
                if (s.received.cardinality() < s.totalChunks) return;   // not done yet: sender will retry
                finish(s, p.data);
            }
            status = s.endStatus;
        }
        // START needs no extra work; a repeated one is just ACKed again.

        byte[] ack = crypto.encrypt(p.sessionId, UdpCrypto.ACK, p.seq, new byte[] {status});
        socket.send(new DatagramPacket(ack, ack.length, client));
        s.wireBytesSent += ack.length;
    }

    private Session startSession(UdpCrypto.Packet p, SocketAddress client) throws IOException {
        ByteBuffer b = ByteBuffer.wrap(p.data);
        long sentAt = b.getLong();
        long size = b.getLong();
        if (finishedSessions.contains(p.sessionId)
                || Math.abs(System.currentTimeMillis() - sentAt) > MAX_START_AGE_MS) {
            System.out.println("Dropped an old START packet (replay)");
            replayedRejected++;
            safeLogEvent(logger, "UDP", "SERVER", String.valueOf(p.sessionId),
            "STALE_START_REPLAY_REJECTED",
            Map.of("age_ms", Math.abs(System.currentTimeMillis() - sentAt)));
            return null;
        }
        String name = Paths.get(new String(p.data, 16, p.data.length - 16, StandardCharsets.UTF_8))
                .getFileName().toString();   // strip any folders from the name

        Session s = new Session();
        s.sessionId = p.sessionId;
        s.fileName = name;
        s.fileSize = size;
        s.totalChunks = (int) ((size + UdpCrypto.CHUNK_SIZE - 1) / UdpCrypto.CHUNK_SIZE);
        s.received = new BitSet(s.totalChunks);
        s.partFile = folder.resolve(name + "." + Long.toHexString(p.sessionId) + ".part");
        s.out = new RandomAccessFile(s.partFile.toFile(), "rw");
        s.transferStartMs = System.currentTimeMillis();
        sessions.put(p.sessionId, s);
        System.out.println("Receiving " + name + " (" + size + " bytes) from " + client);
        return s;
    }

    private void finish(Session s, byte[] expectedHash) throws IOException {
        s.out.close();
        s.out = null;
        byte[] hash;
        try {
            hash = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(s.partFile));
        } catch (Exception e) {
            throw new IOException(e);
        }
        boolean hashMatches = MessageDigest.isEqual(hash, expectedHash);
        if (hashMatches) {
            Path target = folder.resolve(s.fileName);
            for (int i = 1; Files.exists(target); i++) target = folder.resolve(i + "_" + s.fileName);
            Files.move(s.partFile, target);
            s.endStatus = 0;
            System.out.println("Saved " + target.getFileName() + ", SHA-256 verified");
        } else {
            Files.deleteIfExists(s.partFile);
            s.endStatus = 1;
            System.out.println("SHA-256 mismatch, " + s.fileName + " discarded");
        }
        safeLogTransfer(logger, TransferRecord.builder("UDP", "SERVER")
                .sessionId(String.valueOf(s.sessionId))
                .fileName(s.fileName)
                .fileSizeBytes(s.fileSize)
                .wireBytesSent(s.wireBytesSent)
                .wireBytesReceived(s.wireBytesReceived)
                .transferTimeMs(System.currentTimeMillis() - s.transferStartMs)
                .duplicatePackets(s.duplicatePackets)
                .tamperedRejected(tamperedRejected)
                .replayedRejected(replayedRejected)
                .status(hashMatches ? "SUCCESS" : "FAILED_CLEANLY")
                .sha256Expected(StructuredLogger.toHex(expectedHash))
                .sha256Actual(StructuredLogger.toHex(hash))
                .hashMatch(hashMatches)
                .errorMessage(hashMatches ? "" : "SHA-256 mismatch")
                .build());
        tamperedRejected = 0;
        replayedRejected = 0;
        
    }

    /** Ends sessions that went quiet: interrupted ones are cleaned up, finished ones forgotten. */
    private void dropIdleSessions() {
        long now = System.currentTimeMillis();
        for (Iterator<Map.Entry<Long, Session>> it = sessions.entrySet().iterator(); it.hasNext();) {
            Map.Entry<Long, Session> e = it.next();
            Session s = e.getValue();
            boolean done = s.endStatus >= 0;
            if (now - s.lastActive < (done ? LINGER_MS : IDLE_TIMEOUT_MS)) continue;
            if (!done) {
                String msg = "Transfer of " + s.fileName + " interrupted ("
                        + s.received.cardinality() + "/" + s.totalChunks + " chunks); partial file deleted";
                System.out.println(msg);
                safeLogTransfer(logger, TransferRecord.builder("UDP", "SERVER")
                        .sessionId(String.valueOf(s.sessionId))
                        .fileName(s.fileName)
                        .fileSizeBytes(s.fileSize)
                        .wireBytesSent(s.wireBytesSent)
                        .wireBytesReceived(s.wireBytesReceived)
                        .transferTimeMs(now - s.transferStartMs)
                        .duplicatePackets(s.duplicatePackets)
                        .tamperedRejected(tamperedRejected)
                        .replayedRejected(replayedRejected)
                        .status("FAILED_CLEANLY")
                        .hashMatch(false)
                        .errorMessage(msg)
                        .build());
                discard(s);
            }
            finishedSessions.add(e.getKey());
            it.remove();
        }
    }

    private static void discard(Session s) {
        try {
            if (s.out != null) s.out.close();
            if (s.endStatus < 0) Files.deleteIfExists(s.partFile);
        } catch (IOException ignored) {
            // best effort
        }
        s.out = null;
    }
        private static void safeLogTransfer(StructuredLogger logger, TransferRecord record) {
            try {
                logger.logTransfer(record);
            } catch (IOException logErr) {
                System.err.println("StructuredLogger warning: " + logErr.getMessage());
            }
        }
    
        private static void safeLogEvent(StructuredLogger logger, String protocol, String role,
                                         String sessionId, String eventType, Map<String, Object> details) {
            try {
                logger.logEvent(protocol, role, sessionId, eventType, details);
            } catch (IOException logErr) {
                System.err.println("StructuredLogger warning: " + logErr.getMessage());
            }
        }
    
}