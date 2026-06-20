import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class Main {
    static class BackgroundJob {
        int jobNumber;
        long pid;
        String commandString;
        String status;
        Process process;

        public BackgroundJob(int jobNumber, long pid, String commandString, Process process) {
            this.jobNumber = jobNumber;
            this.pid = pid;
            this.commandString = commandString;
            this.status = "Running";
            this.process = process;
        }
    }

    public static void main(String[] args) throws Exception {
        File currentDir = new File(System.getProperty("user.dir"));

        PrintStream originalOut = System.out;
        PrintStream originalErr = System.err;

        Map<String, String> completionRegistry = new HashMap<>();
        List<BackgroundJob> backgroundJobs = new ArrayList<>();

        // Put the terminal into raw mode
        try {
            ProcessBuilder pb = new ProcessBuilder("/bin/sh", "-c", "stty -echo -icanon min 1 < /dev/tty");
            pb.start().waitFor();
        } catch (Exception e) {
            // Fallback for environment constraints
        }

        InputStream in = System.in;

        while (true) {
            reapJobsBeforePrompt(backgroundJobs);

            System.out.print("$ ");
            System.out.flush();

            StringBuilder inputBuffer = new StringBuilder();
            boolean lastKeyWasTab = false; 

            while (true) {
                int readByte = in.read();
                if (readByte == -1) {
                    break;
                }

                char c = (char) readByte;
                boolean currentKeyIsTab = (c == '\t');

                if (c == '\n' || c == '\r') {
                    System.out.print("\n");
                    System.out.flush();
                    break;
                }
                else if (c == '\b' || readByte == 127) {
                    if (inputBuffer.length() > 0) {
                        inputBuffer.deleteCharAt(inputBuffer.length() - 1);
                        System.out.print("\b \b");
                        System.out.flush();
                    }
                }
                else if (c == '\t') {
                    String currentText = inputBuffer.toString();
                    
                    if (!currentText.isEmpty()) {
                        if (currentText.contains(" ")) {
                            String[] parts = currentText.split(" ", 2);
                            String baseCommand = parts[0];

                            if (completionRegistry.containsKey(baseCommand)) {
                                String scriptPath = completionRegistry.get(baseCommand);
                                try {
                                    int lastSpaceIndex = currentText.lastIndexOf(' ');
                                    String currentToken = currentText.substring(lastSpaceIndex + 1);
                                    
                                    String textBeforeCurrentToken = currentText.substring(0, lastSpaceIndex).trim();
                                    String prevToken = "";
                                    if (!textBeforeCurrentToken.isEmpty()) {
                                        int spaceIdx = textBeforeCurrentToken.lastIndexOf(' ');
                                        if (spaceIdx != -1) {
                                            prevToken = textBeforeCurrentToken.substring(spaceIdx + 1);
                                        } else {
                                            prevToken = textBeforeCurrentToken;
                                        }
                                    }

                                    ProcessBuilder scriptBuilder = new ProcessBuilder(scriptPath, baseCommand, currentToken, prevToken);
                                    scriptBuilder.directory(currentDir);

                                    Map<String, String> env = scriptBuilder.environment();
                                    env.put("COMP_LINE", currentText);
                                    env.put("COMP_POINT", String.valueOf(currentText.getBytes().length));

                                    Process scriptProcess = scriptBuilder.start();

                                    BufferedReader reader = new BufferedReader(new InputStreamReader(scriptProcess.getInputStream()));
                                    List<String> scriptCandidates = new ArrayList<>();
                                    String outputLine;
                                    while ((outputLine = reader.readLine()) != null) {
                                        if (!outputLine.trim().isEmpty()) {
                                            scriptCandidates.add(outputLine.trim());
                                        }
                                    }
                                    scriptProcess.waitFor();

                                    if (scriptCandidates.size() == 1) {
                                        String match = scriptCandidates.get(0);
                                        String completedToken = match + " ";
                                        String completion = completedToken.substring(currentToken.length());
                                        inputBuffer.append(completion);
                                        System.out.print(completion);
                                        System.out.flush();
                                    } else if (scriptCandidates.size() > 1) {
                                        String lcp = findLongestCommonPrefix(scriptCandidates);
                                        
                                        if (lcp.length() > currentToken.length()) {
                                            String completion = lcp.substring(currentToken.length());
                                            inputBuffer.append(completion);
                                            System.out.print(completion);
                                            System.out.flush();
                                            currentKeyIsTab = false; 
                                        } else {
                                            if (!lastKeyWasTab) {
                                                System.out.print("\u0007");
                                                System.out.flush();
                                            } else {
                                                Collections.sort(scriptCandidates);
                                                System.out.print("\n");
                                                for (int i = 0; i < scriptCandidates.size(); i++) {
                                                    System.out.print(scriptCandidates.get(i));
                                                    if (i < scriptCandidates.size() - 1) {
                                                        System.out.print("  ");
                                                    }
                                                }
                                                System.out.print("\n$ " + currentText);
                                                System.out.flush();
                                            }
                                        }
                                    } else {
                                        System.out.print("\u0007"); 
                                        System.out.flush();
                                    }
                                } catch (Exception e) {
                                    System.out.print("\u0007");
                                    System.out.flush();
                                }
                            } 
                            else {
                                int lastSpaceIndex = currentText.lastIndexOf(' ');
                                String token = currentText.substring(lastSpaceIndex + 1);
                                
                                String dirPath = "";
                                String prefix = token;
                                File searchDir = currentDir;

                                if (token.contains("/")) {
                                    int lastSlashIndex = token.lastIndexOf('/');
                                    dirPath = token.substring(0, lastSlashIndex + 1); 
                                    prefix = token.substring(lastSlashIndex + 1);     
                                    searchDir = new File(currentDir, dirPath);
                                }

                                List<File> matchedFiles = new ArrayList<>();
                                if (searchDir.exists() && searchDir.isDirectory()) {
                                    File[] files = searchDir.listFiles();
                                    if (files != null) {
                                        for (File file : files) {
                                            if (file.getName().startsWith(prefix)) {
                                                matchedFiles.add(file);
                                            }
                                        }
                                    }
                                }
                                
                                if (matchedFiles.size() == 1) {
                                    File matchFile = matchedFiles.get(0);
                                    String completedToken;
                                    if (matchFile.isDirectory()) {
                                        completedToken = dirPath + matchFile.getName() + "/";
                                    } else {
                                        completedToken = dirPath + matchFile.getName() + " ";
                                    }
                                    
                                    String completion = completedToken.substring(token.length());
                                    inputBuffer.append(completion);
                                    System.out.print(completion);
                                    System.out.flush();
                                } 
                                else if (matchedFiles.size() > 1) {
                                    List<String> fileNames = new ArrayList<>();
                                    for (File file : matchedFiles) {
                                        fileNames.add(file.getName());
                                    }
                                    
                                    String lcp = findLongestCommonPrefix(fileNames);
                                    
                                    if (lcp.length() > prefix.length()) {
                                        String completedToken = dirPath + lcp;
                                        String completion = completedToken.substring(token.length());
                                        inputBuffer.append(completion);
                                        System.out.print(completion);
                                        System.out.flush();
                                        currentKeyIsTab = false; 
                                    } else {
                                        if (!lastKeyWasTab) {
                                            System.out.print("\u0007");
                                            System.out.flush();
                                        } else {
                                            List<String> formattedMatches = new ArrayList<>();
                                            for (File file : matchedFiles) {
                                                if (file.isDirectory()) {
                                                    formattedMatches.add(file.getName() + "/");
                                                } else {
                                                    formattedMatches.add(file.getName());
                                                }
                                            }
                                            Collections.sort(formattedMatches);

                                            System.out.print("\n");
                                            for (int i = 0; i < formattedMatches.size(); i++) {
                                                System.out.print(formattedMatches.get(i));
                                                if (i < formattedMatches.size() - 1) {
                                                    System.out.print("  ");
                                                }
                                            }
                                            System.out.print("\n$ " + currentText);
                                            System.out.flush();
                                        }
                                    }
                                } else {
                                    System.out.print("\u0007"); 
                                    System.out.flush();
                                }
                            }
                        } 
                        else {
                            Set<String> candidatesSet = new HashSet<>();
                            
                            if ("echo".startsWith(currentText)) candidatesSet.add("echo");
                            if ("exit".startsWith(currentText)) candidatesSet.add("exit");
                            if ("pwd".startsWith(currentText)) candidatesSet.add("pwd");
                            if ("cd".startsWith(currentText)) candidatesSet.add("cd");
                            if ("type".startsWith(currentText)) candidatesSet.add("type");
                            if ("complete".startsWith(currentText)) candidatesSet.add("complete");
                            if ("jobs".startsWith(currentText)) candidatesSet.add("jobs");

                            String pathEnv = System.getenv("PATH");
                            if (pathEnv != null) {
                                String[] directories = pathEnv.split(File.pathSeparator);
                                for (String dir : directories) {
                                    File folder = new File(dir);
                                    if (folder.exists() && folder.isDirectory()) {
                                        File[] files = folder.listFiles();
                                        if (files != null) {
                                            for (File file : files) {
                                                if (file.getName().startsWith(currentText) && file.canExecute()) {
                                                    candidatesSet.add(file.getName());
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            List<String> candidates = new ArrayList<>(candidatesSet);
                            Collections.sort(candidates);

                            if (candidates.size() == 1) {
                                String match = candidates.get(0);
                                String completion = (match + " ").substring(currentText.length());
                                inputBuffer.append(completion);
                                System.out.print(completion);
                                System.out.flush();
                            } else if (candidates.size() > 1) {
                                String lcp = findLongestCommonPrefix(candidates);
                                if (lcp.length() > currentText.length()) {
                                    String completion = lcp.substring(currentText.length());
                                    inputBuffer.append(completion);
                                    System.out.print(completion);
                                    System.out.flush();
                                    currentKeyIsTab = false; 
                                } else {
                                    if (!lastKeyWasTab) {
                                        System.out.print("\u0007");
                                        System.out.flush();
                                    } else {
                                        System.out.print("\n");
                                        for (int i = 0; i < candidates.size(); i++) {
                                            System.out.print(candidates.get(i));
                                            if (i < candidates.size() - 1) {
                                                System.out.print("  "); 
                                            }
                                        }
                                        System.out.print("\n$ " + currentText);
                                        System.out.flush();
                                    }
                                }
                            } else {
                                System.out.print("\u0007"); 
                                System.out.flush();
                            }
                        }
                    } else {
                        System.out.print("\u0007"); 
                        System.out.flush();
                    }
                }
                else {
                    inputBuffer.append(c);
                    System.out.print(c);
                    System.out.flush();
                }

                lastKeyWasTab = currentKeyIsTab;
            }

            String input = inputBuffer.toString().trim();
            if (input.isEmpty()) {
                continue;
            }

            // --- CRITICAL CHANGE: PIPELINES WITH BUILT-INS HANDLING ---
            if (input.contains("|")) {
                String[] pipeCommands = input.split("\\|");
                if (pipeCommands.length == 2) {
                    String firstCmdRaw = pipeCommands[0].trim();
                    String secondCmdRaw = pipeCommands[1].trim();
                    List<String> cmd1Args = parseArguments(firstCmdRaw);
                    List<String> cmd2Args = parseArguments(secondCmdRaw);

                    if (!cmd1Args.isEmpty() && !cmd2Args.isEmpty()) {
                        String cmd1 = cmd1Args.get(0);
                        String cmd2 = cmd2Args.get(0);

                        boolean isCmd1Builtin = isBuiltin(cmd1);
                        boolean isCmd2Builtin = isBuiltin(cmd2);

                        // Case A: Built-in command pipes into an external program (e.g., echo text | wc)
                        if (isCmd1Builtin && !isCmd2Builtin) {
                            ByteArrayOutputStream baos = new ByteArrayOutputStream();
                            PrintStream temporaryOut = new PrintStream(baos);
                            System.setOut(temporaryOut);

                            executeBuiltin(cmd1, cmd1Args, currentDir, completionRegistry, backgroundJobs, input, originalOut);

                            System.setOut(originalOut);
                            String outputData = baos.toString();

                            try {
                                ProcessBuilder pb = new ProcessBuilder(cmd2Args).directory(currentDir);
                                pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                                pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                                Process p = pb.start();

                                // Stream intercepted data right into the input stream channel
                                p.getOutputStream().write(outputData.getBytes());
                                p.getOutputStream().flush();
                                p.getOutputStream().close();
                                p.waitFor();
                            } catch (Exception e) {
                                // Fallback
                            }
                        }
                        // Case B: External command pipes into a built-in command (e.g., ls | type exit)
                        else if (!isCmd1Builtin && isCmd2Builtin) {
                            try {
                                ProcessBuilder pb = new ProcessBuilder(cmd1Args).directory(currentDir);
                                Process p = pb.start();

                                // Capture output from process 1 to inject as arguments or standard environment if needed
                                p.waitFor();

                                // Execute built-in command cleanly into user stdout context
                                executeBuiltin(cmd2, cmd2Args, currentDir, completionRegistry, backgroundJobs, input, originalOut);
                            } catch (Exception e) {
                                // Fallback
                            }
                        }
                        // Case C: Standard completely external process pipeline routing execution branch
                        else if (!isCmd1Builtin && !isCmd2Builtin) {
                            try {
                                ProcessBuilder pb1 = new ProcessBuilder(cmd1Args).directory(currentDir);
                                ProcessBuilder pb2 = new ProcessBuilder(cmd2Args).directory(currentDir);

                                pb1.redirectInput(ProcessBuilder.Redirect.INHERIT);
                                pb2.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                                pb2.redirectError(ProcessBuilder.Redirect.INHERIT);

                                List<Process> pipeline = ProcessBuilder.startPipeline(List.of(pb1, pb2));
                                for (Process p : pipeline) {
                                    p.waitFor();
                                }
                            } catch (Exception e) {
                                // Fallback
                            }
                        }
                    }
                    continue;
                }
            }

            List<String> rawArgsList = parseArguments(input);
            if (rawArgsList.isEmpty()) {
                continue;
            }

            // --- REDIRECTION PARSING ---
            String redirectOutFile = null;
            boolean appendOut = false; 
            String redirectErrFile = null;
            boolean appendErr = false; 
            
            List<String> argsList = new ArrayList<>();

            for (int i = 0; i < rawArgsList.size(); i++) {
                String arg = rawArgsList.get(i);
                if ((arg.equals(">") || arg.equals("1>")) && i + 1 < rawArgsList.size()) {
                    redirectOutFile = rawArgsList.get(i + 1);
                    appendOut = false;
                    i++; 
                } else if ((arg.equals(">>") || arg.equals("1>>")) && i + 1 < rawArgsList.size()) {
                    redirectOutFile = rawArgsList.get(i + 1);
                    appendOut = true;
                    i++;
                } else if (arg.equals("2>") && i + 1 < rawArgsList.size()) {
                    redirectErrFile = rawArgsList.get(i + 1);
                    appendErr = false;
                    i++;
                } else if (arg.equals("2>>") && i + 1 < rawArgsList.size()) {
                    redirectErrFile = rawArgsList.get(i + 1);
                    appendErr = true;
                    i++;
                } else {
                    argsList.add(arg);
                }
            }

            if (argsList.isEmpty()) {
                continue;
            }

            boolean isBackgroundJob = false;
            if (argsList.get(argsList.size() - 1).equals("&")) {
                isBackgroundJob = true;
                argsList.remove(argsList.size() - 1);
            }

            if (argsList.isEmpty()) {
                continue;
            }

            String command = argsList.get(0);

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
                    fileErrStream = new PrintStream(new FileOutputStream(errFile, appendErr));
                    System.setErr(fileErrStream);
                }

                if (isBuiltin(command)) {
                    executeBuiltin(command, argsList, currentDir, completionRegistry, backgroundJobs, input, originalOut);
                } else {
                    String executablePath = getPath(command);
                    if (executablePath != null) {
                        try {
                            ProcessBuilder pb = new ProcessBuilder(argsList);
                            pb.directory(currentDir);
                            
                            if (redirectOutFile != null) {
                                if (appendOut) {
                                    pb.redirectOutput(ProcessBuilder.Redirect.appendTo(new File(redirectOutFile)));
                                } else {
                                    pb.redirectOutput(new File(redirectOutFile));
                                }
                            } else {
                                pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                            }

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
                            
                            if (isBackgroundJob) {
                                int nextJobNumber = 1;
                                if (!backgroundJobs.isEmpty()) {
                                    int maxJobNum = 0;
                                    for (BackgroundJob job : backgroundJobs) {
                                        if (job.jobNumber > maxJobNum) {
                                            maxJobNum = job.jobNumber;
                                        }
                                    }
                                    nextJobNumber = maxJobNum + 1;
                                }

                                backgroundJobs.add(new BackgroundJob(nextJobNumber, process.pid(), input, process));
                                System.out.print("[" + nextJobNumber + "] " + process.pid() + "\n");
                                System.out.flush();
                            } else {
                                process.waitFor();
                            }
                        } catch (Exception e) {
                            System.out.print(command + ": command not found\n");
                        }
                    } else {
                        System.out.print(command + ": command not found\n");
                    }
                }
            } finally {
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
    }

    private static boolean isBuiltin(String command) {
        return command.equals("exit") || command.equals("echo") || command.equals("pwd") || 
               command.equals("cd") || command.equals("type") || command.equals("complete") || command.equals("jobs");
    }

    private static void executeBuiltin(String command, List<String> argsList, File currentDir, Map<String, String> completionRegistry, List<BackgroundJob> backgroundJobs, String input, PrintStream originalOut) throws Exception {
        if (command.equals("exit")) {
            System.exit(0);
        }
        else if (command.equals("echo")) {
            StringBuilder sb = new StringBuilder();
            for (int i = 1; i < argsList.size(); i++) {
                sb.append(argsList.get(i));
                if (i < argsList.size() - 1) {
                    sb.append(" ");
                }
            }
            System.out.print(sb.toString() + "\n");
        } 
        else if (command.equals("pwd")) {
            System.out.print(currentDir.getAbsolutePath() + "\n");
        }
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
                    // Updating directory variable context locally
                    System.setProperty("user.dir", targetDir.getAbsolutePath());
                } else {
                    System.out.print("cd: " + targetPath + ": No such file or directory\n");
                }
            } catch (Exception e) {
                System.out.print("cd: " + targetPath + ": No such file or directory\n");
            }
        }
        else if (command.equals("type")) {
            if (argsList.size() > 1) {
                String arg = argsList.get(1);
                if (isBuiltin(arg)) {
                    System.out.print(arg + " is a shell builtin\n");
                } else {
                    String fullPath = getPath(arg);
                    if (fullPath != null) {
                        System.out.print(arg + " is " + fullPath + "\n");
                    } else {
                        System.out.print(arg + ": not found\n");
                    }
                }
            }
        }
        else if (command.equals("complete")) {
            if (argsList.size() > 2) {
                String actionFlag = argsList.get(1);
                if (actionFlag.equals("-p")) {
                    String cmdTarget = argsList.get(2);
                    if (completionRegistry.containsKey(cmdTarget)) {
                        String scriptPath = completionRegistry.get(cmdTarget);
                        System.out.print("complete -C '" + scriptPath + "' " + cmdTarget + "\n");
                    } else {
                        System.out.print("complete: " + cmdTarget + ": no completion specification\n");
                    }
                }
                else if (actionFlag.equals("-C") && argsList.size() > 3) {
                    String scriptPath = argsList.get(2);
                    String cmdTarget = argsList.get(3);
                    completionRegistry.put(cmdTarget, scriptPath);
                }
                else if (actionFlag.equals("-r")) {
                    String cmdTarget = argsList.get(2);
                    completionRegistry.remove(cmdTarget);
                }
            }
        }
        else if (command.equals("jobs")) {
            for (BackgroundJob job : backgroundJobs) {
                if (job.process != null && !job.process.isAlive()) {
                    job.status = "Done";
                }
            }

            int totalJobs = backgroundJobs.size();
            List<BackgroundJob> jobsToRemove = new ArrayList<>();
            
            for (int i = 0; i < totalJobs; i++) {
                BackgroundJob job = backgroundJobs.get(i);
                String marker = " ";
                if (i == totalJobs - 1) marker = "+"; 
                else if (i == totalJobs - 2) marker = "-"; 
                
                String statusField = String.format("%-24s", job.status);
                String cmdOutput = job.commandString;
                if (job.status.equals("Done") && cmdOutput.endsWith(" &")) {
                    cmdOutput = cmdOutput.substring(0, cmdOutput.length() - 2);
                }
                
                System.out.print("[" + job.jobNumber + "]" + marker + "  " + statusField + cmdOutput + "\n");
                if (job.status.equals("Done")) {
                    jobsToRemove.add(job);
                }
            }
            backgroundJobs.removeAll(jobsToRemove);
            System.setOut(originalOut);
            System.out.flush();
        }
    }

    private static void reapJobsBeforePrompt(List<BackgroundJob> backgroundJobs) {
        int totalJobs = backgroundJobs.size();
        List<BackgroundJob> jobsToRemove = new ArrayList<>();
        
        for (int i = 0; i < totalJobs; i++) {
            BackgroundJob job = backgroundJobs.get(i);
            if (job.process != null && !job.process.isAlive()) {
                String marker = " ";
                if (i == totalJobs - 1) marker = "+";
                else if (i == totalJobs - 2) marker = "-";
                
                String statusField = String.format("%-24s", "Done");
                String cmdOutput = job.commandString;
                if (cmdOutput.endsWith(" &")) {
                    cmdOutput = cmdOutput.substring(0, cmdOutput.length() - 2);
                }
                
                System.out.print("[" + job.jobNumber + "]" + marker + "  " + statusField + cmdOutput + "\n");
                jobsToRemove.add(job);
            }
        }
        backgroundJobs.removeAll(jobsToRemove);
        System.out.print(""); 
        System.out.flush(); 
    }

    private static String findLongestCommonPrefix(List<String> strings) {
        if (strings == null || strings.isEmpty()) {
            return "";
        }
        String prefix = strings.get(0);
        for (int i = 1; i < strings.size(); i++) {
            while (strings.get(i).indexOf(prefix) != 0) {
                prefix = prefix.substring(0, prefix.length() - 1);
                if (prefix.isEmpty()) {
                    return "";
                }
            }
        }
        return prefix;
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