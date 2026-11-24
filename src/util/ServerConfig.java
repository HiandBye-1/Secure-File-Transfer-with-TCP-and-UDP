
package util;

public class ServerConfig {

    private String host = "localhost";
    private int port = 5000;
    private String filePath;

    public String getHost() {
        return host;
    }

    public void setHost(String host) {
        this.host = host;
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
