package protocol;

public class FileChunk {
    private int sequenceNumber;
    private byte[] payload;
    private boolean lastChunk;


    
    public FileChunk(int sequenceNumber, byte[] payload, boolean lastChunk) {
        this.sequenceNumber = sequenceNumber;
        this.payload = payload;
        this.lastChunk = lastChunk;
    }

    public int getSequenceNumber() {
        return sequenceNumber;
    }

    public byte[] getPayload() {
        return payload;
    }

    public boolean isLastChunk() {
        return lastChunk;
    }
}
