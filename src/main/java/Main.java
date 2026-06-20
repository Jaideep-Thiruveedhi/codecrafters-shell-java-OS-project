import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;

public class Main {
    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);
        File currentDir = new File(System.getProperty("user.dir"));

        // Save original streams to restore them after each command cycle
        PrintStream originalOut = System.out;
        PrintStream originalErr = System.err;

        while (true) {
            System.out.print("$ ");
            String input = scanner.nextLine().trim();

            if (input.isEmpty()) {
                continue;
            }

            List<String> rawArgsList = parseArguments(input);
            if (rawArgsList.isEmpty()) {
                continue;
            }

            // --- REDIRECTION PARSING ---
            String redirectOutFile = null;
            boolean appendOut = false; 
            String redirectErrFile = null;
            boolean appendErr = false; // Tracks whether to overwrite or append stderr
            
            List<String> argsList = new ArrayList<>();

            for (int i = 0; i < rawArgsList.size(); i++) {
                String arg = rawArgsList.get(i);
                
                // Handle stdout overwrite (> or 1>)
                if ((arg.equals(">") || arg.equals("1>")) && i + 1 < rawArgsList.size()) {
                    redirectOutFile = rawArgsList.get(i + 1);
                    appendOut = false;
                    i++; 
                } 
                // Handle stdout append (>> or 1>>)
                else if ((arg.equals(">>") || arg.equals("1>>")) && i + 1 < rawArgsList.size()) {
                    redirectOutFile = rawArgsList.get(i + 1);
                    appendOut = true;
                    i++;
                }
                // Handle stderr overwrite (2>)
                else if (arg.equals("2>") && i + 1 < rawArgsList.size()) {
                    redirectErrFile = rawArgsList.get(i + 1);
                    appendErr = false;
                    i++;
                } 
                // Handle stderr append (2>>)
                else if (arg.equals("2>>") && i + 1 < rawArgsList.size()) {
                    redirectErrFile = rawArgsList.get(i + 1);
                    appendErr = true;
                    i++;
                }
                else {
                    argsList.add(arg);
                }
            }

            if (argsList.isEmpty()) {
                continue;
            }

            String command = argsList.get(0);

            // Set up streams dynamically based on parsed flags
            PrintStream fileOutStream = null;
            PrintStream fileErrStream = null;

            try {
                if (redirectOutFile != null) {
                    File outFile = new File(redirectOutFile);
                    if (outFile.getParentFile() != null) outFile.getParentFile().mkdirs();
                    fileOutStream = new PrintStream(new FileOutputStream(outFile, appendOut));
                    System.setOut(fileOutStream);
                }

                if (redirectErrFile != null) {
                    File errFile = new File(redirectErrFile);
                    if (errFile.getParentFile() != null) errFile.getParentFile().mkdirs();
                    // Pass appendErr flag (true for append mode, false for overwrite mode)
                    fileErrStream = new PrintStream(new FileOutputStream(errFile, appendErr));
                    System.setErr(fileErrStream);
                }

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
                        if (homeEnv == null) homeEnv = System.getenv("USERPROFILE");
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

                // 6. Handle external program execution
                else {
                    String executablePath = getPath(command);
                    if (executablePath != null) {
                        try {
                            ProcessBuilder pb = new ProcessBuilder(argsList);
                            pb.directory(currentDir);
                            
                            // Route standard output properly
                            if (redirectOutFile != null) {
                                if (appendOut) {
                                    pb.redirectOutput(ProcessBuilder.Redirect.appendTo(new File(redirectOutFile)));
                                } else {
                                    pb.redirectOutput(new File(redirectOutFile));
                                }
                            } else {
                                pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                            }

                            // Route standard error properly using appendTo for append mode
                            if (redirectErrFile != null) {
                                if (appendErr) {
                                    pb.redirectError(ProcessBuilder.Redirect.appendTo(new File(redirectErrFile)));
                                } else {
                                    pb.redirectError(new File(redirectErrFile));
                                }
                            } else {
                                pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                            }
                            
                            pb.redirectInput(ProcessBuilder.Redirect.INHERIT);

                            Process process = pb.start();
                            process.waitFor();
                        } catch (Exception e) {
                            System.out.println(command + ": command not found");
                        }
                    } else {
                        System.out.println(command + ": command not found");
                    }
                }
            } finally {
                // Restore original system streams and clean up files
                if (fileOutStream != null) {
                    fileOutStream.flush();
                    fileOutStream.close();
                    System.setOut(originalOut);
                }
                if (fileErrStream != null) {
                    fileErrStream.flush();
                    fileErrStream.close();
                    System.setErr(originalErr);
                }
            }
        }
        
        scanner.close();
    }

    private static List<String> parseArguments(String input) {
        List<String> result = new ArrayList<>();
        StringBuilder currentArg = new StringBuilder();
        
        boolean inSingleQuotes = false;
        boolean inDoubleQuotes = false;
        boolean hasChars = false; 

        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);

            if (c == '\\' && !inSingleQuotes && !inDoubleQuotes) {
                if (i + 1 < input.length()) {
                    i++; 
                    currentArg.append(input.charAt(i)); 
                    hasChars = true;
                }
            } 
            else if (c == '\\' && inDoubleQuotes) {
                if (i + 1 < input.length()) {
                    char nextChar = input.charAt(i + 1);
                    if (nextChar == '"' || nextChar == '\\' || nextChar == '$' || nextChar == '`') {
                        i++; 
                        currentArg.append(nextChar);
                    } else {
                        currentArg.append(c); 
                    }
                    hasChars = true;
                } else {
                    currentArg.append(c);
                    hasChars = true;
                }
            }
            else if (c == '\'' && !inDoubleQuotes) {
                inSingleQuotes = !inSingleQuotes;
                hasChars = true; 
            } else if (c == '"' && !inSingleQuotes) {
                inDoubleQuotes = !inDoubleQuotes;
                hasChars = true;
            } 
            else if (c == ' ' && !inSingleQuotes && !inDoubleQuotes) {
                if (hasChars) {
                    result.add(currentArg.toString());
                    currentArg.setLength(0);
                    hasChars = false;
                }
            } 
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