import java.io.File;
import java.util.Scanner;

public class Main {
    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);

        while (true) {
            System.out.print("$ ");
            String input = scanner.nextLine().trim();

            if (input.isEmpty()) {
                continue;
            }

            // 1. Handle "exit"
            if (input.equals("exit") || input.startsWith("exit ")) {
                break;
            }

            // 2. Handle "echo"
            else if (input.startsWith("echo ")) {
                System.out.println(input.substring(5));
            } 

            // 3. Handle "type"
            else if (input.startsWith("type ")) {
                String arg = input.substring(5).trim();
                
                // Check if it's a builtin
                if (arg.equals("exit") || arg.equals("echo") || arg.equals("type")) {
                    System.out.println(arg + " is a shell builtin");
                } else {
                    // Search for the executable in the PATH directories
                    String fullPath = getPath(arg);
                    if (fullPath != null) {
                        System.out.println(arg + " is " + fullPath);
                    } else {
                        System.out.println(arg + ": not found");
                    }
                }
            }

            // 4. Handle invalid commands
            else {
                System.out.println(input + ": command not found");
            }
        }
        
        scanner.close();
    }

    // Helper method to look up a command in the environment's PATH
    private static String getPath(String command) {
        String pathEnv = System.getenv("PATH");
        if (pathEnv == null) {
            return null;
        }

        // Use File.pathSeparator to safely split paths on both Linux (:) and Windows (;)
        String[] directories = pathEnv.split(File.pathSeparator);
        for (String directory : directories) {
            File file = new File(directory, command);
            // Check if the file exists and is executable
            if (file.exists() && file.canExecute()) {
                return file.getAbsolutePath();
            }
        }
        return null;
    }
}