import java.util.Scanner;

public class Main {
    public static void main(String[] args) throws Exception {
        // Step 1: Print the prompt
        System.out.print("$ ");

        // Step 2: Read the user's input
        Scanner scanner = new Scanner(System.in);
        String input = scanner.nextLine();
        
        // Step 3: Print the required "command not found" message
        System.out.println(input + ": command not found");
        
        scanner.close();
    }
}