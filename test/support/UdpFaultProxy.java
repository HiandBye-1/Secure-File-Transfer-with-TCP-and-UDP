package support;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.SocketAddress;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

public class UdpFaultProxy implements AutoCloseable {
    @FunctionalInterface
    public interface Policy {
        /**
         * @param fromClient true if client -> server, false if server -> client (ACK)
         * @param count      1-based count in this direction
         * @param data       packet bytes
         * @param forward    call forward.send(bytes) 0, 1, or more times
         */
        void handle(boolean fromClient, int count, byte[] data, Forwarder forward) throws Exception;
    }

    @FunctionalInterface
    public interface Forwarder {
        void send(byte[] bytes) throws Exception;
    }

    private final DatagramSocket socket;
    private final InetAddress loopback;
    private final int serverPort;
    private final Thread worker;
    private volatile boolean running = true;
    private volatile SocketAddress clientAddr;

    private final AtomicInteger clientCount = new AtomicInteger();
    private final AtomicInteger serverCount = new AtomicInteger();

    public UdpFaultProxy(int serverPort, Policy policy) throws Exception {
        this.loopback = InetAddress.getByName("127.0.0.1");
        this.serverPort = serverPort;
        this.socket = new DatagramSocket(0, loopback);

        this.worker = new Thread(() -> {
            byte[] buf = new byte[4096];
            while (running) {
                try {
                    DatagramPacket in = new DatagramPacket(buf, buf.length);
                    socket.receive(in);
                    byte[] payload = Arrays.copyOf(in.getData(), in.getLength());
                    boolean fromClient = in.getPort() != serverPort;

                    if (fromClient) {
                        clientAddr = in.getSocketAddress();
                        int n = clientCount.incrementAndGet();
                        policy.handle(true, n, payload, bytes ->
                                socket.send(new DatagramPacket(bytes, bytes.length, loopback, serverPort)));
                    } else if (clientAddr != null) {
                        int n = serverCount.incrementAndGet();
                        policy.handle(false, n, payload, bytes ->
                                socket.send(new DatagramPacket(bytes, bytes.length, clientAddr)));
                    }
                } catch (Exception e) {
                    if (!running) break;
                }
            }
        }, "udp-fault-proxy");
        this.worker.setDaemon(true);
        this.worker.start();
    }

    public int getPort() {
        return socket.getLocalPort();
    }

    /** Convenience policy: drops all packets for outageMs starting at triggerClientPacket. */
    public static Policy outagePolicy(int triggerClientPacket, long outageMs) {
        AtomicLong resumeAt = new AtomicLong(0);
        return (fromClient, count, data, forward) -> {
            if (fromClient && count == triggerClientPacket) {
                resumeAt.compareAndSet(0, System.currentTimeMillis() + outageMs);
            }
            long until = resumeAt.get();
            if (until > 0 && System.currentTimeMillis() < until) {
                return; // drop during outage
            }
            forward.send(data);
        };
    }

    @Override
    public void close() {
        running = false;
        socket.close();
    }
}