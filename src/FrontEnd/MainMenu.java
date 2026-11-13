
package FrontEnd;

import java.util.Scanner;
import util.Validation;
import util.ServerConfig;
import java.util.InputMismatchException;

public class MainMenu {

    public static void main(String[] args) {
        ServerConfig config = new ServerConfig();
        
        try(Scanner in = new Scanner(System.in)){

            while(true){
            clearScreen();

            System.out.println("==================================");
            System.out.println("       SECURE FILE TRANSFER");
            System.out.println("==================================");
            System.out.println("Server Configuration");
            System.out.println("--------------------");
            System.out.println("Host:     " + config.getHost());
            System.out.println("Port:      Not Set" );
            System.out.println("File Path: Not Set");
            System.out.println("--------------------");
            System.out.println("What port would you like to use? ");
            System.out.print("-> ");
            try{
                int port = in.nextInt();
                System.out.println();
                if(Validation.isGoodPort(port)){
                    config.setPort(port);
                    in.nextLine();
                    secondPage(config, in);
                    break;
                }else{
                    System.out.println("Press enter to continue.");
                    in.nextLine();
                    in.nextLine();
                }
            }catch(InputMismatchException e){
                System.out.println("\nPlease enter a number for port.");
                System.out.println("Press enter to continue.");
                in.nextLine();
                in.nextLine();

            }


            }
        
        }
        System.out.println("Program shutting down.");
    }


    public static void secondPage(ServerConfig config, Scanner in){
                while(true){
                    clearScreen();
                    System.out.println("==================================");
                    System.out.println("       SECURE FILE TRANSFER");
                    System.out.println("==================================");
                    System.out.println("Server Configuration");
                    System.out.println("--------------------");
                    System.out.println("Host:      " + config.getHost());
                    System.out.println("Port:      " + config.getPort() );
                    System.out.println("File Path: Not Set");
                    System.out.println("--------------------");
                    System.out.println("What file path would you like to use?(absolute path): ");
                    System.out.print("->");
                    String filePath = in.nextLine();
                    System.out.println();

                    if(Validation.isGoodFilePath(filePath)){
                        config.setFilePath(filePath);
                        page3(config, in);
                        break;
                    }else{
                        System.out.println("Press enter to continue.");
                        in.nextLine();
                    }
                }
            
    }


    public static void page3(ServerConfig config, Scanner in) {
            boolean end = true;
            while(end){
                clearScreen();
                System.out.println("==================================");
                System.out.println("       SECURE FILE TRANSFER");
                System.out.println("==================================");
                System.out.println("Server Configuration");
                System.out.println("--------------------");
                System.out.println("Host:      " + config.getHost());
                System.out.println("Port:      " + config.getPort() );
                System.out.println("File Path: " + config.getFilePath());
                System.out.println("--------------------");
                System.out.println("Choose an option:");
                System.out.println("1. UDP file transfer");
                System.out.println("2. TCP file transfer");
                System.out.println("3. Exit");
                System.out.print("-> ");
                try{
                    int option = in.nextInt(); 
                    System.out.println();
                    switch(option){
                        case 1:
                            clearScreen();
                            //YOUR UDP ENTRY POINT GOES HERE// USE SERVERCONFIG FOR YOUR HOST AND PORT
                            break;
                        case 2:
                            clearScreen();
                            //YOUR TCP ENTRY POINT GOES HERE// USE SERVERCONFIG FOR YOUR HOST AND PORT
                            break;
                        case 3:
                            end = false;
                            break;
                        default:
                            System.out.println("Please enter a number between 1 and 3.");
                            System.out.println("Press enter to continue.");
                            in.nextLine();
                            in.nextLine();
                    };

                }catch(InputMismatchException e){
                    System.out.println("Please enter a number as an option.");
                    System.out.println("Press enter to continue.");
                    in.nextLine();
                    in.nextLine();
                }
            }

    }



    public static void clearScreen() {
        System.out.print("\033[H\033[2J");
        System.out.flush();
    }
}
