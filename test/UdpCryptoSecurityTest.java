import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.SocketTimeoutException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import udp.UdpSender;
import support.ReceiverHarness;
import udp.UdpCrypto;

public class UdpCryptoSecurityTest {

    private static final String PASS = "test-passphrase-123";

    @Test
    void encryptDecryptRoundTripAndFreshIv() throws Exception {
        UdpCrypto crypto = new UdpCrypto(PASS);
        byte[] payload = "binary-payload".getBytes(StandardCharsets.UTF_8);

        byte[] p1 = crypto.encrypt(42L, UdpCrypto.DATA, 7, payload);
        byte[] p2 = crypto.encrypt(42L, UdpCrypto.DATA, 7, payload);

        // Fresh 12-byte IV (bytes 8..19) on every call
        assertFalse(Arrays.equals(Arrays.copyOfRange(p1, 8, 20), Arrays.copyOfRange(p2, 8, 20)));

        UdpCrypto.Packet dec = crypto.decrypt(p1, p1.length);
        assertNotNull(dec);
        assertEquals(42L, dec.sessionId);
        assertEquals(UdpCrypto.DATA, dec.type);
        assertEquals(7, dec.seq);
        assertArrayEquals(payload, dec.data);
    }

    @Test
    void rejectsTamperedCiphertextTamperedSessionIdWrongKeyAndTruncatedPacket() throws Exception {
        UdpCrypto senderCrypto = new UdpCrypto(PASS);
        UdpCrypto wrongKeyCrypto = new UdpCrypto("wrong-passphrase");
        byte[] pkt = senderCrypto.encrypt(99L, UdpCrypto.DATA, 1, "secret".getBytes(StandardCharsets.UTF_8));

        // 1. Flip 1 bit in ciphertext/tag
        byte[] tamperedBody = pkt.clone();
        tamperedBody[tamperedBody.length - 1] ^= 0x01;
        assertNull(senderCrypto.decrypt(tamperedBody, tamperedBody.length));

        // 2. Flip 1 bit in sessionId (AAD)
        byte[] tamperedSession = pkt.clone();
        tamperedSession[0] ^= 0x01;
        assertNull(senderCrypto.decrypt(tamperedSession, tamperedSession.length));

        // 3. Wrong passphrase
        assertNull(wrongKeyCrypto.decrypt(pkt, pkt.length));

        // 4. Truncated packet
        assertNull(senderCrypto.decrypt(pkt, 10));
    }

    @Test
    void receiverRejectsStaleStartReplayAndUnknownSessionReplay(@TempDir Path tempDir) throws Exception {
        UdpCrypto crypto = new UdpCrypto(PASS);
        try (ReceiverHarness receiver = new ReceiverHarness(tempDir, PASS);
             DatagramSocket sock = new DatagramSocket()) {
            sock.setSoTimeout(400);
            InetAddress lo = InetAddress.getByName("127.0.0.1");

            // Old START (> 30s old) must be dropped as replay
            byte[] name = "old.bin".getBytes(StandardCharsets.UTF_8);
            byte[] oldStartData = ByteBuffer.allocate(16 + name.length)
                    .putLong(System.currentTimeMillis() - 60_000L)
                    .putLong(4L)
                    .put(name).array();
            byte[] oldStartPkt = crypto.encrypt(1001L, UdpCrypto.START, 0, oldStartData);
            sock.send(new DatagramPacket(oldStartPkt, oldStartPkt.length, lo, receiver.getPort()));

            assertTrue(receiver.waitForLog("Dropped an old START packet (replay)", 2_000));
            assertThrows(SocketTimeoutException.class,
                    () -> sock.receive(new DatagramPacket(new byte[2048], 2048)));

            // DATA packet for an unknown session must be dropped as replay
            byte[] bogusData = crypto.encrypt(2002L, UdpCrypto.DATA, 1, new byte[] {1, 2, 3, 4});
            sock.send(new DatagramPacket(bogusData, bogusData.length, lo, receiver.getPort()));

            assertTrue(receiver.waitForLog("Dropped a packet from an unknown session (replay or expired)", 2_000));
            assertFalse(Files.exists(tempDir.resolve("old.bin")));
        }
    }
    
    @Test
    void receiverRejectsSha256MismatchAndDoesNotSaveFile(@TempDir Path tempDir) throws Exception {
        UdpCrypto crypto = new UdpCrypto(PASS);
        long sessionId = 7777L;
        try (ReceiverHarness receiver = new ReceiverHarness(tempDir, PASS);
             DatagramSocket sock = new DatagramSocket()) {
            sock.setSoTimeout(1_000);
            InetAddress lo = InetAddress.getByName("127.0.0.1");

            // Send valid START (seq 0)
            byte[] name = "corrupt.bin".getBytes(StandardCharsets.UTF_8);
            byte[] startData = ByteBuffer.allocate(16 + name.length)
                    .putLong(System.currentTimeMillis()).putLong(4L).put(name).array();
            sendAndExpectAck(sock, crypto, lo, receiver.getPort(), sessionId, UdpCrypto.START, 0, startData, (byte) 0);

            // Send valid DATA (seq 1)
            sendAndExpectAck(sock, crypto, lo, receiver.getPort(), sessionId, UdpCrypto.DATA, 1, new byte[] {9, 8, 7, 6}, (byte) 0);

            // Send END (seq 2) with deliberately wrong 32-byte hash
            byte[] badHash = new byte[32];
            sendAndExpectAck(sock, crypto, lo, receiver.getPort(), sessionId, UdpCrypto.END, 2, badHash, (byte) 1);

            assertTrue(receiver.waitForLog("SHA-256 mismatch", 2_000));
            assertFalse(Files.exists(tempDir.resolve("corrupt.bin")));
        }
    }

    private static void sendAndExpectAck(
            DatagramSocket sock, UdpCrypto crypto, InetAddress host, int port,
            long sessionId, byte type, int seq, byte[] data, byte expectedStatus) throws Exception {
        byte[] pkt = crypto.encrypt(sessionId, type, seq, data);
        sock.send(new DatagramPacket(pkt, pkt.length, host, port));
        DatagramPacket in = new DatagramPacket(new byte[2048], 2048);
        sock.receive(in);
        UdpCrypto.Packet ack = crypto.decrypt(in.getData(), in.getLength());
        assertNotNull(ack);
        assertEquals(UdpCrypto.ACK, ack.type);
        assertEquals(seq, ack.seq);
        assertEquals(expectedStatus, ack.data[0]);
    }
    @Test
    void receiverSanitizesPathTraversalFileName(@TempDir Path tempDir) throws Exception {
        Path outDir = Files.createDirectory(tempDir.resolve("received"));
        UdpCrypto crypto = new UdpCrypto(PASS);
        long sessionId = 8888L;
        byte[] content = "safe-bytes".getBytes(StandardCharsets.UTF_8);

        try (ReceiverHarness receiver = new ReceiverHarness(outDir, PASS);
             DatagramSocket sock = new DatagramSocket()) {
            sock.setSoTimeout(1_000);
            InetAddress lo = InetAddress.getByName("127.0.0.1");

            byte[] evilName = "../../escape.bin".getBytes(StandardCharsets.UTF_8);
            byte[] startData = ByteBuffer.allocate(16 + evilName.length)
                    .putLong(System.currentTimeMillis()).putLong(content.length).put(evilName).array();
            sendAndExpectAck(sock, crypto, lo, receiver.getPort(), sessionId, UdpCrypto.START, 0, startData, (byte) 0);
            sendAndExpectAck(sock, crypto, lo, receiver.getPort(), sessionId, UdpCrypto.DATA, 1, content, (byte) 0);

            byte[] hash = MessageDigest.getInstance("SHA-256").digest(content);
            sendAndExpectAck(sock, crypto, lo, receiver.getPort(), sessionId, UdpCrypto.END, 2, hash, (byte) 0);

            assertTrue(Files.exists(outDir.resolve("escape.bin")));
            assertFalse(Files.exists(tempDir.resolve("escape.bin")));
            assertArrayEquals(content, Files.readAllBytes(outDir.resolve("escape.bin")));
        }
    }

    @Test
    void receiverIgnoresOutOfOrderFutureSequenceAndCompletesTransfer(@TempDir Path tempDir) throws Exception {
        Path outDir = Files.createDirectory(tempDir.resolve("received"));
        UdpCrypto crypto = new UdpCrypto(PASS);
        long sessionId = 9999L;
        byte[] content = "ordered-data".getBytes(StandardCharsets.UTF_8);

        try (ReceiverHarness receiver = new ReceiverHarness(outDir, PASS);
             DatagramSocket sock = new DatagramSocket()) {
            sock.setSoTimeout(400);
            InetAddress lo = InetAddress.getByName("127.0.0.1");

            byte[] name = "ordered.bin".getBytes(StandardCharsets.UTF_8);
            byte[] startData = ByteBuffer.allocate(16 + name.length)
                    .putLong(System.currentTimeMillis()).putLong(content.length).put(name).array();
            sendAndExpectAck(sock, crypto, lo, receiver.getPort(), sessionId, UdpCrypto.START, 0, startData, (byte) 0);

            // Send a future packet (seq 5 when receiver expects seq 1): must be silently ignored
            byte[] futurePkt = crypto.encrypt(sessionId, UdpCrypto.DATA, 5, "bad".getBytes(StandardCharsets.UTF_8));
            sock.send(new DatagramPacket(futurePkt, futurePkt.length, lo, receiver.getPort()));
            assertThrows(SocketTimeoutException.class,
                    () -> sock.receive(new DatagramPacket(new byte[2048], 2048)));

            // Now send real seq 1 and END seq 2
            sendAndExpectAck(sock, crypto, lo, receiver.getPort(), sessionId, UdpCrypto.DATA, 1, content, (byte) 0);
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(content);
            sendAndExpectAck(sock, crypto, lo, receiver.getPort(), sessionId, UdpCrypto.END, 2, hash, (byte) 0);

            assertArrayEquals(content, Files.readAllBytes(outDir.resolve("ordered.bin")));
        }
    }

    @Test
    void senderFailsCleanlyWithWrongPassphrase(@TempDir Path tempDir) throws Exception {
        Path outDir = Files.createDirectory(tempDir.resolve("received"));
        Path src = Files.write(tempDir.resolve("secret.bin"), "top-secret".getBytes(StandardCharsets.UTF_8));

        try (ReceiverHarness receiver = new ReceiverHarness(outDir, PASS)) {
            IOException ex = assertThrows(IOException.class,
                    () -> UdpSender.send(src, "127.0.0.1", receiver.getPort(), "wrong-passphrase"));
            assertTrue(ex.getMessage().contains("no ACK for packet 0"));
            assertTrue(receiver.waitForLog("Dropped a packet that failed authentication", 2_000));
            assertFalse(Files.exists(outDir.resolve("secret.bin")));
        }
    }
}