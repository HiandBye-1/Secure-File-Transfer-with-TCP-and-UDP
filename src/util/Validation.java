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

    public static boolean isGoodDirectory(String folderPath) {

    if (folderPath == null || folderPath.isBlank()) {
        System.out.println("Folder path cannot be empty.");
        return false;
    }

    File folder = new File(folderPath);

    try {
        // Create directory if it doesn't exist
        if (!folder.exists() && !folder.mkdirs()) {
        System.out.println("Could not create destination folder.");
        return false;
        }       

        if (!folder.isDirectory()) {
            System.out.println("Path must point to a directory.");
            return false;
        }

        if (!folder.canWrite()) {
            System.out.println("Directory is not writable.");
            return false;
        }

        return true;

    } catch (SecurityException e) {
        System.out.println("Permission denied: " + e.getMessage());
        return false;
    }
}
}
