package tcp;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.OutputStream;
import java.net.Socket;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import javax.net.ssl.SSLServerSocket;

import protocol.Acknowledgment;
import protocol.ErrorMessage;
import protocol.FileChunk;
import protocol.FileInfo;
import protocol.MessageType;
import protocol.TransferProtocol;
import protocol.TransferRequest;
import protocol.TransferResult;
import util.StructuredLogger;
import util.TransferRecord;


public class TcpReceiver {

    public static final int MAX_CLIENTS = 8;
    public static final int READ_TIMEOUT_MS = 30_000;

    private final Path folder;
    private final SSLServerSocket serverSocket;
    private final ExecutorService workers = Executors.newFixedThreadPool(MAX_CLIENTS);
    private final Set<Socket> activeClients = ConcurrentHashMap.newKeySet();
    private final AtomicInteger clientCounter = new AtomicInteger();
    private final StructuredLogger logger = StructuredLogger.fromEnvironment();
    private volatile boolean running = true;

    private TcpReceiver(int port, Path folder, Path certOut) throws Exception {
        this.folder = Files.createDirectories(folder);
        this.serverSocket = (SSLServerSocket) TcpTls.forServer(certOut)
                .getServerSocketFactory().createServerSocket(port);
        this.serverSocket.setEnabledProtocols(TcpTls.PROTOCOLS);
    }
    public static TcpReceiver start(int port, String folder) throws Exception {
        return start(port, Paths.get(folder), TcpTls.certPath());
    }

    /** Same as above, with an explicit place to write the server certificate (used by tests). */
    public static TcpReceiver start(int port, Path folder, Path certOut) throws Exception {
        TcpReceiver server = new TcpReceiver(port, folder, certOut);
        Thread thread = new Thread(server::acceptLoop, "tcp-receiver");
        thread.setDaemon(true);
        thread.start();
        System.out.println("TCP server listening on port " + server.getPort() + " (TLS 1.3)");
        System.out.println("Server certificate written to " + certOut.toAbsolutePath());
        return server;
    }

    public int getPort() {
        return serverSocket.getLocalPort();
    }

    public void stop() {
        running = false;
        try {
            serverSocket.close();
        } catch (IOException ignored) {
        }
        for (Socket s : activeClients) {
            try {
                s.close();
            } catch (IOException ignored) {
            }
        }
        workers.shutdownNow();
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 2) {
            System.out.println("usage: java -cp out tcp.TcpReceiver <port> <folder>");
            return;
        }
        start(Integer.parseInt(args[0]), args[1]);
        Thread.currentThread().join();
    }

    private void acceptLoop() {
        while (running) {
            try {
                Socket client = serverSocket.accept();
                activeClients.add(client);
                int id = clientCounter.incrementAndGet();
                workers.submit(() -> handleClient(client, id));
            } catch (SocketException e) {
                if (running) System.out.println("TCP accept error: " + e.getMessage());
            } catch (IOException e) {
                System.out.println("TCP accept error: " + e.getMessage());
            }
        }
    }
    private void handleClient(Socket socket, int id) {
        String sessionId = "tcp-" + id;
        long start = System.currentTimeMillis();
        Path partFile = null;
        String fileName = "";
        long fileSize = 0;
        long received = 0;
        CountingStreams.In countIn = null;
        CountingStreams.Out countOut = null;

        try (socket) {
            socket.setSoTimeout(READ_TIMEOUT_MS);
            countIn = new CountingStreams.In(socket.getInputStream());
            countOut = new CountingStreams.Out(socket.getOutputStream());
            DataInputStream in = new DataInputStream(new BufferedInputStream(countIn));
            DataOutputStream out = new DataOutputStream(new BufferedOutputStream(countOut));

            try {
                TcpWire.expect(in, MessageType.TRANSFER_REQUEST);
                TransferRequest req = TcpWire.readTransferRequestBody(in);
                if (req.getProtocol() != TransferProtocol.TCP) {
                    throw new TcpWire.ProtocolException("WRONG_PROTOCOL", "This server only accepts TCP transfers");
                }
                TcpWire.expect(in, MessageType.FILE_INFO);
                FileInfo info = TcpWire.readFileInfoBody(in);
                Path namePath = Paths.get(info.getFileName()).getFileName();
                fileName = namePath == null ? "" : namePath.toString();
                fileSize = info.getFileSize();
                if (fileName.isBlank() || fileName.equals(".") || fileName.equals("..")) {
                    throw new TcpWire.ProtocolException("BAD_FILE_INFO", "Invalid file name");
                }
                System.out.println("[" + sessionId + "] receiving " + fileName + " (" + fileSize + " bytes)");
                TcpWire.writeAck(out, new Acknowledgment(0, true));

                partFile = folder.resolve("." + fileName + "." + sessionId + ".part");
                MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
                int expectedSeq = 0;
                try (OutputStream file = new BufferedOutputStream(Files.newOutputStream(partFile))) {
                    boolean last = false;
                    while (!last) {
                        TcpWire.expect(in, MessageType.FILE_DATA);
                        FileChunk chunk = TcpWire.readFileChunkBody(in);
                        if (chunk.getSequenceNumber() != expectedSeq) {
                            throw new TcpWire.ProtocolException("BAD_SEQUENCE",
                                    "Expected chunk " + expectedSeq + " but got " + chunk.getSequenceNumber());
                        }
                        received += chunk.getPayload().length;
                        if (received > fileSize) {
                            throw new TcpWire.ProtocolException("SIZE_MISMATCH", "Client sent more data than announced");
                        }
                        file.write(chunk.getPayload());
                        sha256.update(chunk.getPayload());
                        last = chunk.isLastChunk();
                        expectedSeq++;
                    }
                }
                if (received != fileSize) {
                    throw new TcpWire.ProtocolException("SIZE_MISMATCH",
                            "Announced " + fileSize + " bytes but received " + received);
                }
                TcpWire.expect(in, MessageType.TRANSFER_COMPLETE);
                TransferResult claimed = TcpWire.readTransferCompleteBody(in);
                String actualHash = StructuredLogger.toHex(sha256.digest());
                if (!actualHash.equalsIgnoreCase(claimed.getFileHash())) {
                    log(sessionId, fileName, fileSize, countIn, countOut, start, "FAILED_CLEANLY",
                            claimed.getFileHash(), actualHash, "SHA-256 mismatch");
                    throw new TcpWire.ProtocolException("HASH_MISMATCH", "SHA-256 of received file does not match");
                }

                Path target = folder.resolve(fileName);
                for (int i = 1; Files.exists(target); i++) target = folder.resolve(i + "_" + fileName);
                Files.move(partFile, target);
                partFile = null;

                TcpWire.writeTransferComplete(out, new TransferResult(true, actualHash, "Saved as " + target.getFileName()));
                System.out.println("[" + sessionId + "] saved " + target.getFileName() + ", SHA-256 verified");
                log(sessionId, fileName, fileSize, countIn, countOut, start, "SUCCESS", actualHash, actualHash, "");

            } catch (TcpWire.ProtocolException e) {
                System.out.println("[" + sessionId + "] rejected: " + e.getCode() + " - " + e.getMessage());
                if (!"HASH_MISMATCH".equals(e.getCode())) {
                    log(sessionId, fileName, fileSize, countIn, countOut, start, "FAILED_CLEANLY", "", "",
                            e.getCode() + ": " + e.getMessage());
                }
                try {
                    TcpWire.writeError(out, new ErrorMessage(e.getCode(), e.getMessage()));
                } catch (IOException ignored) {
                }
            }
        } catch (Exception e) {
            String reason;
            if (e instanceof SocketTimeoutException) reason = "no data for " + READ_TIMEOUT_MS + " ms";
            else if (e instanceof EOFException) reason = "client disconnected mid-transfer";
            else if (!running) reason = "server stopped mid-transfer";
            else reason = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            System.out.println("[" + sessionId + "] transfer failed: " + reason + " (" + received + " bytes received); partial file deleted");
            log(sessionId, fileName, fileSize, countIn, countOut, start, "FAILED_CLEANLY", "", "", reason);
        } finally {
            activeClients.remove(socket);
            if (partFile != null) {
                try {
                    Files.deleteIfExists(partFile);
                } catch (IOException ignored) {
                }
            }
        }
    }
    private void log(String sessionId, String fileName, long fileSize, CountingStreams.In in, CountingStreams.Out out,
                     long start, String status, String expected, String actual, String error) {
        try {
            logger.logTransfer(TransferRecord.builder("TCP", "SERVER")
                    .sessionId(sessionId)
                    .fileName(fileName)
                    .fileSizeBytes(fileSize)
                    .wireBytesSent(out == null ? 0 : out.count())
                    .wireBytesReceived(in == null ? 0 : in.count())
                    .transferTimeMs(System.currentTimeMillis() - start)
                    .status(status)
                    .sha256Expected(expected)
                    .sha256Actual(actual)
                    .hashMatch("SUCCESS".equals(status))
                    .errorMessage(error)
                    .build());
        } catch (IOException logErr) {
            System.err.println("StructuredLogger warning: " + logErr.getMessage());
        }
    }
}
