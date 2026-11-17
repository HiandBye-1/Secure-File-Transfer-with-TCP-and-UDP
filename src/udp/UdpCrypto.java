package udp;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Encryption shared by the UDP sender and receiver.
 *
 * Every datagram looks like:  sessionId (8) | iv (12) | AES-GCM ciphertext + tag
 * The ciphertext holds:       type (1) | sequence number (4) | data
 *
 * AES-GCM both hides the data and detects tampering: if any byte is changed,
 * decrypt() fails and the packet is dropped. The session id is authenticated
 * too, so a packet cannot be moved into another session.
 */
public class UdpCrypto {
    public static final byte START = 1, DATA = 2, END = 3, ACK = 4;
    public static final int CHUNK_SIZE = 1024;

    private static final SecureRandom RANDOM = new SecureRandom();
    private final SecretKeySpec key;

    /** Both sides turn the same passphrase into the same AES-256 key. */
    public UdpCrypto(String passphrase) throws Exception {
        byte[] hash = MessageDigest.getInstance("SHA-256").digest(passphrase.getBytes(StandardCharsets.UTF_8));
        key = new SecretKeySpec(hash, "AES");
    }

    public byte[] encrypt(long sessionId, byte type, int seq, byte[] data) throws Exception {
        byte[] plain = ByteBuffer.allocate(5 + data.length).put(type).putInt(seq).put(data).array();
        byte[] iv = new byte[12];
        RANDOM.nextBytes(iv);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(128, iv));
        cipher.updateAAD(ByteBuffer.allocate(8).putLong(sessionId).array());
        byte[] encrypted = cipher.doFinal(plain);
        return ByteBuffer.allocate(8 + 12 + encrypted.length).putLong(sessionId).put(iv).put(encrypted).array();
    }

    /** Returns the decrypted packet, or null if it was tampered with or uses the wrong key. */
    public Packet decrypt(byte[] buf, int len) {
        try {
            ByteBuffer in = ByteBuffer.wrap(buf, 0, len);
            long sessionId = in.getLong();
            byte[] iv = new byte[12];
            in.get(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, iv));
            cipher.updateAAD(buf, 0, 8);
            ByteBuffer plain = ByteBuffer.wrap(cipher.doFinal(buf, 20, len - 20));
            byte type = plain.get();
            int seq = plain.getInt();
            byte[] data = new byte[plain.remaining()];
            plain.get(data);
            return new Packet(sessionId, type, seq, data);
        } catch (Exception e) {
            return null;
        }
    }

    public static class Packet {
        public final long sessionId;
        public final byte type;
        public final int seq;
        public final byte[] data;

        Packet(long sessionId, byte type, int seq, byte[] data) {
            this.sessionId = sessionId;
            this.type = type;
            this.seq = seq;
            this.data = data;
        }
    }
}
