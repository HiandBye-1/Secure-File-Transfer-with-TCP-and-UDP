package udp;

import java.io.ByteArrayOutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.SocketAddress;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;

/**
 * UDP server. Receives files one at a time and saves them to a folder.
 *
 *   java -cp out udp.UdpReceiver <port> <folder> <passphrase>
 */
public class UdpReceiver {
    private static final long MAX_START_AGE_MS = 30_000;

    public static void main(String[] args) throws Exception {
        if (args.length != 3) {
            System.out.println("usage: java -cp out udp.UdpReceiver <port> <folder> <passphrase>");
            return;
        }
        int port = Integer.parseInt(args[0]);
        Path folder = Files.createDirectories(Paths.get(args[1]));
        UdpCrypto crypto = new UdpCrypto(args[2]);

        try (DatagramSocket socket = new DatagramSocket(port)) {
            System.out.println("UDP server listening on port " + port);
            byte[] buf = new byte[2048];

            long sessionId = 0;      // current transfer
            int expectedSeq = 0;     // next packet we need
            String fileName = null;
            ByteArrayOutputStream file = null;

            while (true) {
                DatagramPacket in = new DatagramPacket(buf, buf.length);
                socket.receive(in);
                SocketAddress client = in.getSocketAddress();

                UdpCrypto.Packet p = crypto.decrypt(in.getData(), in.getLength());
                if (p == null) {
                    System.out.println("Dropped a packet that failed authentication (tampered or wrong key)");
                    continue;
                }

                // A START with a new session id begins a new transfer
                if (p.type == UdpCrypto.START && p.sessionId != sessionId) {
                    ByteBuffer b = ByteBuffer.wrap(p.data);
                    long sentAt = b.getLong();
                    long size = b.getLong();
                    if (Math.abs(System.currentTimeMillis() - sentAt) > MAX_START_AGE_MS) {
                        System.out.println("Dropped an old START packet (replay)");
                        continue;
                    }
                    sessionId = p.sessionId;
                    expectedSeq = 0;
                    fileName = Paths.get(new String(p.data, 16, p.data.length - 16, StandardCharsets.UTF_8))
                            .getFileName().toString();   // strip any folders from the name
                    file = new ByteArrayOutputStream();
                    System.out.println("Receiving " + fileName + " (" + size + " bytes) from " + client);
                }

                if (p.sessionId != sessionId) {
                    System.out.println("Dropped a packet from an unknown session (replay)");
                    continue;
                }

                byte status = 0;
                if (p.seq == expectedSeq) {
                    // New packet, in order: use it
                    if (p.type == UdpCrypto.DATA) {
                        file.write(p.data);
                    } else if (p.type == UdpCrypto.END) {
                        byte[] content = file.toByteArray();
                        byte[] hash = MessageDigest.getInstance("SHA-256").digest(content);
                        if (MessageDigest.isEqual(hash, p.data)) {
                            Files.write(folder.resolve(fileName), content);
                            System.out.println("Saved " + fileName + ", SHA-256 verified");
                        } else {
                            status = 1;
                            System.out.println("SHA-256 mismatch, " + fileName + " discarded");
                        }
                    }
                    expectedSeq++;
                } else if (p.seq < expectedSeq) {
                    // Duplicate (our ACK was lost): ACK again but don't use it
                    System.out.println("Duplicate packet " + p.seq + " ignored");
                } else {
                    continue;   // from the future: can't happen with stop-and-wait
                }

                byte[] ack = crypto.encrypt(sessionId, UdpCrypto.ACK, p.seq, new byte[] {status});
                socket.send(new DatagramPacket(ack, ack.length, client));
            }
        }
    }
}
