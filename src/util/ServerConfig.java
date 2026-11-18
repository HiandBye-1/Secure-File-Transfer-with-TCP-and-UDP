package util;

public class ServerConfig {

    private final String host = "localhost";
    private int port = 5000;
    private String filePath;

    public String getHost() {
        return host;
    }

    public int getPort() {
        return port;
    }

    public String getFilePath() {
        return filePath;
    }

    public void setFilePath(String filePath) {
        this.filePath = filePath;
    }

    public void setPort(int port) {
        this.port = port;
    }

}
