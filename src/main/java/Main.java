import java.io.File;
import java.util.ArrayList;
import java.util.List;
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

            // 3. Handle "pwd"
            else if (input.equals("pwd")) {
                // Print the current working directory
                System.out.println(System.getProperty("user.dir"));
            }

            // 4. Handle "type"
            else if (input.startsWith("type ")) {
                String arg = input.substring(5).trim();
                
                // Add "pwd" to the list of known shell builtins
                if (arg.equals("exit") || arg.equals("echo") || arg.equals("type") || arg.equals("pwd")) {
                    System.out.println(arg + " is a shell builtin");
                } else {
                    String fullPath = getPath(arg);
                    if (fullPath != null) {
                        System.out.println(arg + " is " + fullPath);
                    } else {
                        System.out.println(arg + ": not found");
                    }
                }
            }

            // 5. Handle external program execution
            else {
                String[] parts = input.split(" ");
                String command = parts[0];
                String executablePath = getPath(command);
                
                if (executablePath != null) {
                    List<String> commandList = new ArrayList<>();
                    commandList.add(command);
                    for (int i = 1; i < parts.length; i++) {
                        commandList.add(parts[i]);
                    }
                    
                    try {
                        ProcessBuilder pb = new ProcessBuilder(commandList);
                        pb.inheritIO();
                        Process process = pb.start();
                        process.waitFor();
                    } catch (Exception e) {
                        System.out.println(command + ": command not found");
                    }
                } else {
                    System.out.println(input + ": command not found");
                }
            }
        }
        
        scanner.close();
    }

    private static String getPath(String command) {
        String pathEnv = System.getenv("PATH");
        if (pathEnv == null) {
            return null;
        }

        String[] directories = pathEnv.split(File.pathSeparator);
        for (String directory : directories) {
            File file = new File(directory, command);
            if (file.exists() && file.canExecute()) {
                return file.getAbsolutePath();
            }
        }
        return null;
    }
}