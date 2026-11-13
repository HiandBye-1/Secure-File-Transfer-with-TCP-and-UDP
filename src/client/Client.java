package client;
import java.io.*;
import java.net.*;


public class Client {

    public static void main(String[] args)throws IOException{
        if(args.length > 2){
            System.out.println("Only two arguments are required.");
            return;
        }else if(args.length < 2){
            System.out.println("Please enter a port number and the host name.");
            return;
        }

        int port = 0;
        try{
            port = Integer.parseInt(args[1]);
            if(port <= 0 || port > 65535){
                System.out.println("Please enter a valid port number between 1 and 65535.");
                return;
            }
        }catch(NumberFormatException e){
            System.out.println("Please enter a valid port number.");
            return;
        }

        
        try(Socket socket = new Socket(args[0], port)){
            System.out.println("Client connected to " + args[0] + ":" + port);
        }

        
    }
}
