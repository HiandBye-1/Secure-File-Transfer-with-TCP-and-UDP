import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import tcp.TcpReceiver;
import tcp.TcpSender;

public class TcpTransferTest {

  static Path makeFile(Path folder, String name, int size, long seed) throws IOException {
      byte[] data = new byte[size];
    Random rand = new Random(seed);
    rand.nextBytes(data);
       Path file = folder.resolve(name);
    Files.write(file, data);
      return file;
  }
    static int countFiles(Path folder) throws IOException {
     if (!Files.isDirectory(folder)) {
        return 0;
     }
      Stream<Path> files = Files.list(folder);
     int count = (int) files.count();
       files.close();
     return count;
    }

  static boolean partFileExists(Path folder) throws IOException {
    if (!Files.isDirectory(folder)) return false;
      Stream<Path> files = Files.list(folder);
    boolean found = files.anyMatch(p -> p.getFileName().toString().endsWith(".part"));
      files.close();
     return found;
  }
    @Test
    void normalSecureBinaryTransferMatchesSha256(@TempDir Path tempDir) throws Exception {
      Path cert = tempDir.resolve("server.crt");
        Path received = tempDir.resolve("received");
      Path file = makeFile(tempDir, "photo.bin", 2 * 1024 * 1024, 1);

       TcpReceiver server = TcpReceiver.start(0, received, cert);
      try {
          TcpSender.send(file, "localhost", server.getPort(), cert);

        String originalHash = TcpSender.sha256(file);
           String receivedHash = TcpSender.sha256(received.resolve("photo.bin"));
          assertEquals(originalHash, receivedHash);
      } finally {
        server.stop();
      }
    }
  @Test
  void handlesPartialReadsAndWritesAcrossOddSizes(@TempDir Path tempDir) throws Exception {
     Path cert = tempDir.resolve("server.crt");
    Path received = tempDir.resolve("received");
      int[] sizes = {0, 1, 13, 65536, 65537, 2 * 1024 * 1024};

    TcpReceiver server = TcpReceiver.start(0, received, cert);
     try {
        for (int i = 0; i < sizes.length; i++) {
          int size = sizes[i];
            Path file = makeFile(tempDir, "size_" + size + ".bin", size, size);
          TcpSender.send(file, "localhost", server.getPort(), cert);

             Path gotFile = received.resolve(file.getFileName());
          assertEquals(size, Files.size(gotFile));
            assertEquals(TcpSender.sha256(file), TcpSender.sha256(gotFile));
        }
     } finally {
       server.stop();
     }
  }
    @Test
    void supportsTwoConcurrentClients(@TempDir Path tempDir) throws Exception {
        Path cert = tempDir.resolve("server.crt");
      Path received = tempDir.resolve("received");
        Path fileA = makeFile(tempDir, "client_a.bin", 8 * 1024 * 1024, 10);
      Path fileB = makeFile(tempDir, "client_b.bin", 8 * 1024 * 1024, 20);

      TcpReceiver server = TcpReceiver.start(0, received, cert);
        int port = server.getPort();
      ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
         Future<String> clientA = pool.submit(() -> TcpSender.send(fileA, "localhost", port, cert));
           Future<String> clientB = pool.submit(() -> TcpSender.send(fileB, "localhost", port, cert));
          clientA.get();
         clientB.get();

          assertEquals(TcpSender.sha256(fileA), TcpSender.sha256(received.resolve("client_a.bin")));
            assertEquals(TcpSender.sha256(fileB), TcpSender.sha256(received.resolve("client_b.bin")));
        } finally {
          pool.shutdownNow();
         server.stop();
        }
    }
  @Test
  void stopsCleanlyWhenServerDisconnectsMidTransfer(@TempDir Path tempDir) throws Exception {
      Path cert = tempDir.resolve("server.crt");
    Path received = tempDir.resolve("received");
      Path bigFile = makeFile(tempDir, "big.bin", 96 * 1024 * 1024, 7);

    TcpReceiver server = TcpReceiver.start(0, received, cert);
      int port = server.getPort();
    ExecutorService pool = Executors.newSingleThreadExecutor();
     try {
        Future<String> transfer = pool.submit(() -> TcpSender.send(bigFile, "localhost", port, cert));

          long giveUpTime = System.currentTimeMillis() + 10000;
        while (!partFileExists(received) && System.currentTimeMillis() < giveUpTime) {
            Thread.sleep(1);
        }
          assertTrue(partFileExists(received), "transfer never started");

        server.stop();
           Exception e = assertThrows(Exception.class, () -> transfer.get());
        assertTrue(e.getCause() instanceof IOException);

          Thread.sleep(500);
        assertEquals(0, countFiles(received));
     } finally {
        pool.shutdownNow();
          server.stop();
     }
  }
    @Test
    void rejectsServerWithUntrustedCertificate(@TempDir Path tempDir) throws Exception {
      Path realCert = tempDir.resolve("real.crt");
        Path wrongCert = tempDir.resolve("wrong.crt");
      Path received = tempDir.resolve("received");
         Path file = makeFile(tempDir, "secret.bin", 1024, 3);

        TcpReceiver otherServer = TcpReceiver.start(0, tempDir.resolve("other"), wrongCert);
      otherServer.stop();

         TcpReceiver server = TcpReceiver.start(0, received, realCert);
      try {
          Exception e = assertThrows(IOException.class, () -> TcpSender.send(file, "localhost", server.getPort(), wrongCert));
         assertTrue(e.getMessage().contains("TLS handshake failed"));
            assertEquals(0, countFiles(received));
      } finally {
         server.stop();
      }
    }
}
