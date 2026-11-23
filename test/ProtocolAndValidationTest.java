import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import protocol.Acknowledgment;
import protocol.ErrorMessage;
import protocol.FileChunk;
import protocol.FileInfo;
import protocol.MessageType;
import protocol.TransferProtocol;
import protocol.TransferRequest;
import protocol.TransferResult;
import util.ServerConfig;
import util.Validation;

public class ProtocolAndValidationTest {

    @Test
    void validationPortBoundaries() {
        assertTrue(Validation.isGoodPort(1));
        assertTrue(Validation.isGoodPort(5000));
        assertTrue(Validation.isGoodPort(65535));

        assertFalse(Validation.isGoodPort(0));
        assertFalse(Validation.isGoodPort(-1));
        assertFalse(Validation.isGoodPort(65536));
        assertFalse(Validation.isGoodPort(Integer.MIN_VALUE));
        assertFalse(Validation.isGoodPort(Integer.MAX_VALUE));
    }

    @Test
    void validationFilePathNormalAndBoundaryCases(@TempDir Path tempDir) throws Exception {
        assertFalse(Validation.isGoodFilePath(null));
        assertFalse(Validation.isGoodFilePath(""));
        assertFalse(Validation.isGoodFilePath("   "));
        assertFalse(Validation.isGoodFilePath(tempDir.resolve("missing.bin").toString()));
        assertFalse(Validation.isGoodFilePath(tempDir.toString())); // directory, not a file

        Path validFile = Files.write(tempDir.resolve("sample.bin"), new byte[] {1, 2, 3});
        assertTrue(Validation.isGoodFilePath(validFile.toString()));
    }

    @Test
    void validationDirectoryNormalCreationAndInvalidCases(@TempDir Path tempDir) throws Exception {
        assertFalse(Validation.isGoodDirectory(null));
        assertFalse(Validation.isGoodDirectory(""));
        assertFalse(Validation.isGoodDirectory("   "));

        // Existing writable directory
        assertTrue(Validation.isGoodDirectory(tempDir.toString()));

        // Nonexistent nested directory should be created via mkdirs()
        Path nestedDir = tempDir.resolve("sub/received");
        assertFalse(Files.exists(nestedDir));
        assertTrue(Validation.isGoodDirectory(nestedDir.toString()));
        assertTrue(Files.isDirectory(nestedDir));

        // Path pointing to a regular file must fail
        Path regularFile = Files.write(tempDir.resolve("not_a_dir.txt"), new byte[] {42});
        assertFalse(Validation.isGoodDirectory(regularFile.toString()));
    }

    @Test
    void serverConfigDefaultsAndSetters() {
        ServerConfig config = new ServerConfig();
        assertEquals("localhost", config.getHost());
        assertEquals(5000, config.getPort());
        assertNull(config.getFilePath());

        config.setPort(9090);
        config.setFilePath("sample.bin");
        assertEquals(9090, config.getPort());
        assertEquals("sample.bin", config.getFilePath());
    }

    @Test
    void protocolEnumsAndMessageModels() {
        assertEquals(6, MessageType.values().length);
        assertEquals(2, TransferProtocol.values().length);

        TransferRequest req = new TransferRequest(TransferProtocol.UDP, MessageType.TRANSFER_REQUEST);
        assertEquals(TransferProtocol.UDP, req.getProtocol());
        assertEquals(MessageType.TRANSFER_REQUEST, req.getType());

        FileInfo info = new FileInfo("archive.bin", 4096L);
        assertEquals("archive.bin", info.getFileName());
        assertEquals(4096L, info.getFileSize());

        byte[] data = new byte[] {10, 20, 30};
        FileChunk chunk = new FileChunk(1, data, false);
        assertEquals(1, chunk.getSequenceNumber());
        assertArrayEquals(data, chunk.getPayload());
        assertFalse(chunk.isLastChunk());

        FileChunk emptyFinalChunk = new FileChunk(2, new byte[0], true);
        assertEquals(0, emptyFinalChunk.getPayload().length);
        assertTrue(emptyFinalChunk.isLastChunk());

        Acknowledgment okAck = new Acknowledgment(1, true);
        assertEquals(1, okAck.getSequenceNumber());
        assertTrue(okAck.isSuccess());

        Acknowledgment failAck = new Acknowledgment(2, false);
        assertEquals(2, failAck.getSequenceNumber());
        assertFalse(failAck.isSuccess());

        ErrorMessage err = new ErrorMessage("HASH_MISMATCH", "SHA-256 verification failed");
        assertEquals("HASH_MISMATCH", err.getErrorCode());
        assertEquals("SHA-256 verification failed", err.getMessage());

        TransferResult result = new TransferResult(true, "abc123", "Transfer complete");
        assertTrue(result.isSuccess());
        assertEquals("abc123", result.getFileHash());
        assertEquals("Transfer complete", result.getMessage());
    }
}