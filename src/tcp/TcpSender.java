package tcp;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import javax.net.ssl.SSLHandshakeException;
import javax.net.ssl.SSLSocket;
import protocol.Acknowledgment;
import protocol.FileInfo;
import protocol.MessageType;
import protocol.TransferProtocol;
import protocol.TransferRequest;
import protocol.TransferResult;
import util.StructuredLogger;
import util.TransferRecord;

public class TcpSender {

  public static final int CONNECT_TIMEOUT_MS = 10000;
    public static final int READ_TIMEOUT_MS = 30000;

  public static String send(Path file, String host, int port) throws Exception {
      return send(file, host, port, TcpTls.certPath());
  }
    public static String send(Path file, String host, int port, Path serverCert) throws Exception {
      StructuredLogger logger = StructuredLogger.fromEnvironment();
        long startTime = System.currentTimeMillis();
      long fileSize = 0;
         String hash = "";
      CountingStreams.In countIn = null;
        CountingStreams.Out countOut = null;
      SSLSocket socket = null;

      try {
          fileSize = Files.size(file);
        hash = sha256(file);

           socket = (SSLSocket) TcpTls.forClient(serverCert).getSocketFactory().createSocket();
         socket.setEnabledProtocols(TcpTls.PROTOCOLS);
        socket.connect(new InetSocketAddress(host, port), CONNECT_TIMEOUT_MS);
          socket.setSoTimeout(READ_TIMEOUT_MS);
        socket.startHandshake();

         countIn = new CountingStreams.In(socket.getInputStream());
           countOut = new CountingStreams.Out(socket.getOutputStream());
        DataInputStream in = new DataInputStream(new BufferedInputStream(countIn));
          DataOutputStream out = new DataOutputStream(new BufferedOutputStream(countOut, 128 * 1024));

        TransferRequest request = new TransferRequest(TransferProtocol.TCP, MessageType.TRANSFER_REQUEST);
           TcpWire.writeTransferRequest(out, request);
         TcpWire.writeFileInfo(out, new FileInfo(file.getFileName().toString(), fileSize));

          TcpWire.expect(in, MessageType.ACK);
        Acknowledgment ack = TcpWire.readAckBody(in);
           if (!ack.isSuccess()) {
             throw new IOException("server did not accept the file");
           }

         byte[] buffer = new byte[TcpWire.MAX_CHUNK_SIZE];
        long sent = 0;
           int seq = 0;
         InputStream fileIn = new BufferedInputStream(Files.newInputStream(file));
          boolean last = false;
        while (!last) {
             int n = fileIn.readNBytes(buffer, 0, buffer.length);
           sent = sent + n;
              if (sent >= fileSize || n < buffer.length) {
                last = true;
              }
            TcpWire.writeFileChunk(out, seq, buffer, n, last);
              seq++;
        }
           fileIn.close();

        if (sent != fileSize) {
             throw new IOException("file changed while sending (expected " + fileSize + " bytes, read " + sent + ")");
        }
          TcpWire.writeTransferComplete(out, new TransferResult(true, hash, "sent"));
         TcpWire.expect(in, MessageType.TRANSFER_COMPLETE);
        TransferResult result = TcpWire.readTransferCompleteBody(in);
           if (!result.isSuccess() || !hash.equalsIgnoreCase(result.getFileHash())) {
              throw new IOException("server could not verify the file: " + result.getMessage());
           }
         long timeMs = System.currentTimeMillis() - startTime;
        log(logger, file, fileSize, countIn, countOut, timeMs, "SUCCESS", hash, result.getFileHash(), "");
           return fileSize + " bytes in " + timeMs + " ms, SHA-256 verified (" + result.getMessage() + ")";

      } catch (SSLHandshakeException e) {
          String reason = "TLS handshake failed: the server's certificate does not match " + serverCert
                + " (restarted server or wrong certificate?)";
         log(logger, file, fileSize, countIn, countOut, System.currentTimeMillis() - startTime, "FAILED_CLEANLY", hash, "", reason);
          throw new IOException(reason, e);
      } catch (Exception e) {
         String reason = e.getMessage();
           if (reason == null) {
             reason = e.getClass().getSimpleName();
           }
          log(logger, file, fileSize, countIn, countOut, System.currentTimeMillis() - startTime, "FAILED_CLEANLY", hash, "", reason);
        throw e;

      } finally {
          if (socket != null) {
            try {
                socket.close();
            } catch (IOException ignored) {
            }
          }
      }
    }
  public static String sha256(Path file) throws Exception {
      MessageDigest digest = MessageDigest.getInstance("SHA-256");
    byte[] buffer = new byte[64 * 1024];
       InputStream in = Files.newInputStream(file);
     int n = in.read(buffer);
      while (n != -1) {
          digest.update(buffer, 0, n);
        n = in.read(buffer);
      }
        in.close();
     return StructuredLogger.toHex(digest.digest());
  }
    private static void log(StructuredLogger logger, Path file, long fileSize, CountingStreams.In in,
                      CountingStreams.Out out, long timeMs, String status, String expected, String actual, String error) {
       long bytesSent = 0;
      long bytesReceived = 0;
        if (out != null) bytesSent = out.count();
       if (in != null) bytesReceived = in.count();

      try {
          logger.logTransfer(TransferRecord.builder("TCP", "CLIENT")
                .fileName(file.getFileName().toString())
              .fileSizeBytes(fileSize)
                  .wireBytesSent(bytesSent)
                .wireBytesReceived(bytesReceived)
              .transferTimeMs(timeMs)
                .status(status)
                  .sha256Expected(expected)
                .sha256Actual(actual)
              .hashMatch(status.equals("SUCCESS"))
                .errorMessage(error)
                  .build());
      } catch (IOException logError) {
         System.err.println("StructuredLogger warning: " + logError.getMessage());
      }
    }
}
