package util;
import java.io.File;

public class Validation {
    public static boolean isGoodPort(int port){
        if(port <= 0 || port > 65535){
            System.out.println("Please enter a valid port number between 1 and 65535.");
            return false;
        }
        return true;
    }

    public static boolean isGoodFilePath(String filePath) {
    if (filePath == null || filePath.isBlank()) {
        System.out.println("File path cannot be empty.");
        return false;
    }

    File file = new File(filePath);

    if (!file.exists()) {
        System.out.println("File does not exist.");
        return false;
    }

    if (!file.isFile()) {
        System.out.println("Path must point to a file.");
        return false;
    }

    if (!file.canRead()) {
        System.out.println("File cannot be read.");
        return false;
    }

    return true;
}
}
