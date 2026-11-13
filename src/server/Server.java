package server;
//serversocket
import java.net.*;
import java.io.*;

public class Server {
    ServerSocket serverSocket;  


    public Server(int port) throws IOException {
        serverSocket = new ServerSocket(port);
    }

    
    public static void main(String[] args) throws IOException {
        int port=0;

        if(args.length > 1){
            System.out.println("Only one argument is required.");
            return;
        }else if(args.length == 0){
            System.out.println("Please enter a port number.");
            return;
        }



        try{
            port = Integer.parseInt(args[0]);
            if(port <= 0 || port > 65535){
                System.out.println("Please enter a valid port number between 1 and 65535.");
                return;
            }
        }catch(NumberFormatException e){
            System.out.println("Please enter a valid port number.");
            return;
        }

        Server server = new Server(port);
        try(ServerSocket serverSocket = server.serverSocket;
            Socket socket = serverSocket.accept();
            ){
            System.out.println("Client connected");

        }


    }
}
