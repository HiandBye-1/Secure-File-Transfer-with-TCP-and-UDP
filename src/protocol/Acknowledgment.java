package protocol;

public class Acknowledgment {
    private int sequenceNumber;
    private boolean success;


    
    public Acknowledgment(int sequenceNumber, boolean success) {
        this.sequenceNumber = sequenceNumber;
        this.success = success;
    }

    public int getSequenceNumber() {
        return sequenceNumber;
    }

    public boolean isSuccess() {
        return success;
    }
}
