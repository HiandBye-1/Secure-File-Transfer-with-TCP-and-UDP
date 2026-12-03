package tcp;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import protocol.Acknowledgment;
import protocol.ErrorMessage;
import protocol.FileChunk;
import protocol.FileInfo;
import protocol.MessageType;
import protocol.TransferProtocol;
import protocol.TransferRequest;
import protocol.TransferResult;

public class TcpWire {

  public static final int MAX_CHUNK_SIZE = 64 * 1024;
    public static final int MAX_FILE_NAME_LENGTH = 255;

  public static void writeTransferRequest(DataOutputStream out, TransferRequest req) throws IOException {
      out.writeByte(MessageType.TRANSFER_REQUEST.ordinal());
    out.writeByte(req.getProtocol().ordinal());
      out.flush();
  }
    public static void writeFileInfo(DataOutputStream out, FileInfo info) throws IOException {
     out.writeByte(MessageType.FILE_INFO.ordinal());
       out.writeUTF(info.getFileName());
     out.writeLong(info.getFileSize());
      out.flush();
    }
  public static void writeFileChunk(DataOutputStream out, int seq, byte[] data, int length, boolean last) throws IOException {
    out.writeByte(MessageType.FILE_DATA.ordinal());
      out.writeInt(seq);
     out.writeBoolean(last);
       out.writeInt(length);
    out.write(data, 0, length);
  }
    public static void writeAck(DataOutputStream out, Acknowledgment ack) throws IOException {
      out.writeByte(MessageType.ACK.ordinal());
        out.writeInt(ack.getSequenceNumber());
      out.writeBoolean(ack.isSuccess());
       out.flush();
    }
  public static void writeError(DataOutputStream out, ErrorMessage err) throws IOException {
     out.writeByte(MessageType.ERROR.ordinal());
    out.writeUTF(err.getErrorCode());
       out.writeUTF(err.getMessage());
     out.flush();
  }
    public static void writeTransferComplete(DataOutputStream out, TransferResult result) throws IOException {
      String hash = result.getFileHash();
        if (hash == null) hash = "";
      String message = result.getMessage();
     if (message == null) message = "";

        out.writeByte(MessageType.TRANSFER_COMPLETE.ordinal());
      out.writeBoolean(result.isSuccess());
         out.writeUTF(hash);
      out.writeUTF(message);
        out.flush();
    }
  public static MessageType readType(DataInputStream in) throws IOException {
      int code = in.readUnsignedByte();
    MessageType[] types = MessageType.values();
      if (code >= types.length) {
         throw new ProtocolException("BAD_MESSAGE", "Unknown message type code " + code);
      }
    return types[code];
  }
    public static void expect(DataInputStream in, MessageType expected) throws IOException {
      MessageType actual = readType(in);
        if (actual == MessageType.ERROR) {
          ErrorMessage err = readErrorBody(in);
         throw new ProtocolException(err.getErrorCode(), "Peer reported: " + err.getMessage());
        }
      if (actual != expected) {
          throw new ProtocolException("BAD_SEQUENCE", "Expected " + expected + " but got " + actual);
       }
    }
  public static TransferRequest readTransferRequestBody(DataInputStream in) throws IOException {
     int code = in.readUnsignedByte();
    TransferProtocol[] protocols = TransferProtocol.values();
       if (code >= protocols.length) {
        throw new ProtocolException("BAD_MESSAGE", "Unknown transfer protocol code " + code);
       }
     return new TransferRequest(protocols[code], MessageType.TRANSFER_REQUEST);
  }
    public static FileInfo readFileInfoBody(DataInputStream in) throws IOException {
       String name = in.readUTF();
      long size = in.readLong();

        if (name.isEmpty() || name.length() > MAX_FILE_NAME_LENGTH) {
          throw new ProtocolException("BAD_FILE_INFO", "File name is empty or too long");
        }
      if (size < 0) {
         throw new ProtocolException("BAD_FILE_INFO", "Negative file size");
      }
        return new FileInfo(name, size);
    }

  public static FileChunk readFileChunkBody(DataInputStream in) throws IOException {
      int seq = in.readInt();
    boolean last = in.readBoolean();
       int length = in.readInt();

     if (length < 0 || length > MAX_CHUNK_SIZE) {
         throw new ProtocolException("BAD_CHUNK", "Chunk length " + length + " out of range");
     }

      byte[] data = new byte[length];
    in.readFully(data);
       return new FileChunk(seq, data, last);
  }

    public static Acknowledgment readAckBody(DataInputStream in) throws IOException {
      int seq = in.readInt();
       boolean success = in.readBoolean();
      return new Acknowledgment(seq, success);
    }

  public static ErrorMessage readErrorBody(DataInputStream in) throws IOException {
     String code = in.readUTF();
       String message = in.readUTF();
    return new ErrorMessage(code, message);
  }

    public static TransferResult readTransferCompleteBody(DataInputStream in) throws IOException {
       boolean success = in.readBoolean();
     String hash = in.readUTF();
        String message = in.readUTF();
      return new TransferResult(success, hash, message);
    }

  public static class ProtocolException extends IOException {
      private static final long serialVersionUID = 1L;
    private String code;

       public ProtocolException(String code, String message) {
        super(message);
          this.code = code;
       }
     public String getCode() {
         return code;
     }
  }
}
