package protocol;

public class TransferResult {
    private boolean success;
    private String fileHash;
    private String message;

    
    public TransferResult(boolean success, String fileHash, String message) {
        this.success = success;
        this.fileHash = fileHash;
        this.message = message;
    }

    public boolean isSuccess() {
        return success;
    }

    public String getFileHash() {
        return fileHash;
    }

    public String getMessage() {
        return message;
    }
}
