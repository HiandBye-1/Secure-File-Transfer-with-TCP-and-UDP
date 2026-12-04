package tcp;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.SecureRandom;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.util.Base64;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;

public class TcpTls {

  public static final String[] PROTOCOLS = {"TLSv1.3"};
    public static final Path DEFAULT_CERT = Path.of("certs", "tcp-server.crt");

  public static Path certPath() {
      String custom = System.getenv("SFT_TCP_CERT");
    if (custom == null || custom.isBlank()) {
        return DEFAULT_CERT;
    }
      return Path.of(custom);
  }
    public static SSLContext forServer(Path certOut) throws Exception {
      char[] password = randomPassword();
        Path tempDir = Files.createTempDirectory("sft-tls");
      Path keystoreFile = tempDir.resolve("server.p12");
      try {
          runKeytool("-genkeypair", "-alias", "sft", "-keyalg", "EC", "-groupname", "secp256r1",
                "-validity", "30", "-storetype", "PKCS12", "-keystore", keystoreFile.toString(),
              "-storepass", new String(password), "-dname", "CN=Secure File Transfer TCP Server");

         KeyStore keystore = KeyStore.getInstance("PKCS12");
        InputStream in = Files.newInputStream(keystoreFile);
          keystore.load(in, password);
        in.close();

           Certificate cert = keystore.getCertificate("sft");
        Path parent = certOut.toAbsolutePath().getParent();
          if (parent != null) {
            Files.createDirectories(parent);
          }
         String encoded = Base64.getMimeEncoder(64, "\n".getBytes()).encodeToString(cert.getEncoded());
        String pem = "-----BEGIN CERTIFICATE-----\n" + encoded + "\n-----END CERTIFICATE-----\n";
           Files.writeString(certOut, pem);
        KeyManagerFactory kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
          kmf.init(keystore, password);
       SSLContext context = SSLContext.getInstance("TLSv1.3");
        context.init(kmf.getKeyManagers(), null, null);
          return context;
      } finally {
         Files.deleteIfExists(keystoreFile);
        Files.deleteIfExists(tempDir);
      }
    }
  public static SSLContext forClient(Path certFile) throws Exception {
      if (!Files.isReadable(certFile)) {
         throw new IOException("Server certificate not found at " + certFile.toAbsolutePath()
              + ". Start the TCP server first (it creates this file), or copy it from the server machine.");
      }

     byte[] certBytes = Files.readAllBytes(certFile);
       CertificateFactory factory = CertificateFactory.getInstance("X.509");
     Certificate cert = factory.generateCertificate(new ByteArrayInputStream(certBytes));

        KeyStore trusted = KeyStore.getInstance(KeyStore.getDefaultType());
      trusted.load(null, null);
         trusted.setCertificateEntry("sft-server", cert);

      TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        tmf.init(trusted);
     SSLContext context = SSLContext.getInstance("TLSv1.3");
       context.init(null, tmf.getTrustManagers(), null);
     return context;
  }
    private static void runKeytool(String... args) throws Exception {
       String keytoolName = "keytool";
      if (System.getProperty("os.name").toLowerCase().contains("win")) {
          keytoolName = "keytool.exe";
      }
        Path keytool = Path.of(System.getProperty("java.home"), "bin", keytoolName);

      String[] command = new String[args.length + 1];
         command[0] = keytool.toString();
      for (int i = 0; i < args.length; i++) {
          command[i + 1] = args[i];
      }
        Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
       String output = new String(process.getInputStream().readAllBytes());
      boolean finished = process.waitFor(30, TimeUnit.SECONDS);
        if (!finished || process.exitValue() != 0) {
           throw new IOException("keytool could not create the TLS certificate: " + output.trim());
        }
    }
  private static char[] randomPassword() {
     byte[] bytes = new byte[24];
       new SecureRandom().nextBytes(bytes);
     return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes).toCharArray();
  }
}
