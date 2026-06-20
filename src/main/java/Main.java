import java.util.Scanner;

public class Main {
    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);

        while (true) {
            System.out.print("$ ");
            String input = scanner.nextLine().trim();

            // Check if the command starts with "exit"
            if (input.equals("exit") || input.startsWith("exit ")) {
                break; // Exit the loop and close the shell
            }

            // If it's not a valid command, print the error
            System.out.println(input + ": command not found");
        }
        
        scanner.close();
    }
}