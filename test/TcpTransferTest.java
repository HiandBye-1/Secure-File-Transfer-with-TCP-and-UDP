import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Path;

@Disabled("Pending TCP client/server implementation in src/server and src/client")
public class TcpTransferTest {

    @Test
    void normalSecureBinaryTransferMatchesSha256(@TempDir Path tempDir) {
        // TODO: Start TLS TCP server, transfer binary file, assert SHA-256 match
    }

    @Test
    void handlesPartialReadsAndWritesAcrossOddSizes(@TempDir Path tempDir) {
        // TODO: Transfer 0, 1, 13, 65537, and 2MB binary files, assert SHA-256 match
    }

    @Test
    void supportsTwoConcurrentClients(@TempDir Path tempDir) {
        // TODO: Launch two TCP clients concurrently with distinct binary files, assert both succeed
    }

    @Test
    void stopsCleanlyWhenServerDisconnectsMidTransfer(@TempDir Path tempDir) {
        // TODO: Terminate TCP server mid-transfer, assert clean client failure and no valid output file
    }
}