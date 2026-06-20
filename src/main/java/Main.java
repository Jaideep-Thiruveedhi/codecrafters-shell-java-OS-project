import java.util.Scanner;

public class Main {
    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);

        // Keep the shell running indefinitely
        while (true) {
            // Step 1: Print the prompt
            System.out.print("$ ");

            // Step 2: Wait for user input
            String input = scanner.nextLine();

            // Step 3: Print the "command not found" message
            System.out.println(input + ": command not found");
        }
    }
}