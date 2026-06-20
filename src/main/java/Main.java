import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;

public class Main {
    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);
        File currentDir = new File(System.getProperty("user.dir"));

        while (true) {
            System.out.print("$ ");
            String input = scanner.nextLine().trim();

            if (input.isEmpty()) {
                continue;
            }

            List<String> argsList = parseArguments(input);
            if (argsList.isEmpty()) {
                continue;
            }

            String command = argsList.get(0);

            // 1. Handle "exit"
            if (command.equals("exit")) {
                break;
            }

            // 2. Handle "echo"
            else if (command.equals("echo")) {
                StringBuilder sb = new StringBuilder();
                for (int i = 1; i < argsList.size(); i++) {
                    sb.append(argsList.get(i));
                    if (i < argsList.size() - 1) {
                        sb.append(" ");
                    }
                }
                System.out.println(sb.toString());
            } 

            // 3. Handle "pwd"
            else if (command.equals("pwd")) {
                System.out.println(currentDir.getAbsolutePath());
            }

            // 4. Handle "cd"
            else if (command.equals("cd")) {
                String targetPath = argsList.size() > 1 ? argsList.get(1) : "~";
                File targetDir;

                if (targetPath.equals("~")) {
                    String homeEnv = System.getenv("HOME");
                    if (homeEnv == null) {
                        homeEnv = System.getenv("USERPROFILE");
                    }
                    targetDir = new File(homeEnv);
                } else if (targetPath.startsWith("/")) {
                    targetDir = new File(targetPath);
                } else {
                    targetDir = new File(currentDir, targetPath);
                }

                try {
                    targetDir = targetDir.getCanonicalFile();
                    if (targetDir.exists() && targetDir.isDirectory()) {
                        currentDir = targetDir;
                    } else {
                        System.out.println("cd: " + targetPath + ": No such file or directory");
                    }
                } catch (Exception e) {
                    System.out.println("cd: " + targetPath + ": No such file or directory");
                }
            }

            // 5. Handle "type"
            else if (command.equals("type")) {
                if (argsList.size() > 1) {
                    String arg = argsList.get(1);
                    if (arg.equals("exit") || arg.equals("echo") || arg.equals("type") || arg.equals("pwd") || arg.equals("cd")) {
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
            }

            // 6. Handle external program execution (like cat, etc.)
            else {
                String executablePath = getPath(command);
                if (executablePath != null) {
                    try {
                        ProcessBuilder pb = new ProcessBuilder(argsList);
                        pb.directory(currentDir);
                        pb.inheritIO();
                        Process process = pb.start();
                        process.waitFor();
                    } catch (Exception e) {
                        System.out.println(command + ": command not found");
                    }
                } else {
                    System.out.println(command + ": command not found");
                }
            }
        }
        
        scanner.close();
    }

    // Updated parser handling unquoted, single-quoted, and conditional double-quoted backslash behaviors
    private static List<String> parseArguments(String input) {
        List<String> result = new ArrayList<>();
        StringBuilder currentArg = new StringBuilder();
        
        boolean inSingleQuotes = false;
        boolean inDoubleQuotes = false;
        boolean hasChars = false; 

        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);

            // 1. Handle backslash strictly OUTSIDE of quotes
            if (c == '\\' && !inSingleQuotes && !inDoubleQuotes) {
                if (i + 1 < input.length()) {
                    i++; 
                    currentArg.append(input.charAt(i)); 
                    hasChars = true;
                }
            } 
            // 2. Handle backslash INSIDE double quotes
            else if (c == '\\' && inDoubleQuotes) {
                if (i + 1 < input.length()) {
                    char nextChar = input.charAt(i + 1);
                    // Inside double quotes, only escape ", \, $, and `
                    if (nextChar == '"' || nextChar == '\\' || nextChar == '$' || nextChar == '`') {
                        i++; // Skip the backslash character index
                        currentArg.append(nextChar);
                    } else {
                        currentArg.append(c); // Treat backslash literally
                    }
                    hasChars = true;
                } else {
                    currentArg.append(c);
                    hasChars = true;
                }
            }
            // 3. Handle quotes
            else if (c == '\'' && !inDoubleQuotes) {
                inSingleQuotes = !inSingleQuotes;
                hasChars = true; 
            } else if (c == '"' && !inSingleQuotes) {
                inDoubleQuotes = !inDoubleQuotes;
                hasChars = true;
            } 
            // 4. Handle space delimiter
            else if (c == ' ' && !inSingleQuotes && !inDoubleQuotes) {
                if (hasChars) {
                    result.add(currentArg.toString());
                    currentArg.setLength(0);
                    hasChars = false;
                }
            } 
            // 5. Handle standard characters
            else {
                currentArg.append(c);
                hasChars = true;
            }
        }

        if (hasChars) {
            result.add(currentArg.toString());
        }

        return result;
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