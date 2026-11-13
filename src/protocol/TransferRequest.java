package protocol;

public class TransferRequest {
    private TransferProtocol protocol;
    private MessageType type;


    
    public TransferRequest(TransferProtocol protocol, MessageType type) {
        this.protocol = protocol;
        this.type = type;
    }

    public TransferProtocol getProtocol() {
        return protocol;
    }

    public MessageType getType() {
        return type;
    }

}
