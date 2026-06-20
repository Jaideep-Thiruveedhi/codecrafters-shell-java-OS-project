import java.io.BufferedReader;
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

    static class Job {
        int jobNumber;
        long pid;
        String command;
        String status;
        Process process;

        Job(int jobNumber, long pid, String command, Process process) {
            this.jobNumber = jobNumber;
            this.pid = pid;
            this.command = command;
            this.status = "Running";
            this.process = process;
        }
    }

    static List<Job> jobList = new ArrayList<>();
    static int jobCounter = 1;
    static int currentJobNumber = -1;  // Most recently launched job
    static int previousJobNumber = -1; // Previously launched job
    static Set<Integer> shownDoneJobs = new HashSet<>();  // Track which done jobs have been displayed

    public static void main(String[] args) throws Exception {
        File currentDir = new File(System.getProperty("user.dir"));

        PrintStream originalOut = System.out;
        PrintStream originalErr = System.err;

        Map<String, String> completionRegistry = new HashMap<>();

        try {
            ProcessBuilder pb = new ProcessBuilder("/bin/sh", "-c", "stty -echo -icanon min 1 < /dev/tty");
            pb.start().waitFor();
        } catch (Exception e) {}

        InputStream in = System.in;

        while (true) {
            // Automatically reap completed background jobs before each prompt
            reapJobs(originalOut, true);
            System.out.print("$ ");
            System.out.flush();

            StringBuilder inputBuffer = new StringBuilder();
            boolean lastKeyWasTab = false;

            while (true) {
                int readByte = in.read();
                if (readByte == -1) break;

                char c = (char) readByte;
                boolean currentKeyIsTab = (c == '\t');

                if (c == '\n' || c == '\r') {
                    System.out.print("\n");
                    System.out.flush();
                    break;
                } else if (c == '\b' || readByte == 127) {
                    if (inputBuffer.length() > 0) {
                        inputBuffer.deleteCharAt(inputBuffer.length() - 1);
                        System.out.print("\b \b");
                        System.out.flush();
                    }
                } else if (c == '\t') {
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
                                        prevToken = spaceIdx != -1 ? textBeforeCurrentToken.substring(spaceIdx + 1) : textBeforeCurrentToken;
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
                                        if (!outputLine.trim().isEmpty()) scriptCandidates.add(outputLine.trim());
                                    }
                                    scriptProcess.waitFor();

                                    if (scriptCandidates.size() == 1) {
                                        String completion = (scriptCandidates.get(0) + " ").substring(currentToken.length());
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
                                            if (!lastKeyWasTab) { System.out.print("\007"); System.out.flush(); }
                                            else {
                                                Collections.sort(scriptCandidates);
                                                System.out.print("\n");
                                                for (int i = 0; i < scriptCandidates.size(); i++) {
                                                    System.out.print(scriptCandidates.get(i));
                                                    if (i < scriptCandidates.size() - 1) System.out.print("  ");
                                                }
                                                System.out.print("\n$ " + currentText);
                                                System.out.flush();
                                            }
                                        }
                                    } else { System.out.print("\007"); System.out.flush(); }
                                } catch (Exception e) { System.out.print("\007"); System.out.flush(); }
                            } else {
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
                                            if (file.getName().startsWith(prefix)) matchedFiles.add(file);
                                        }
                                    }
                                }

                                if (matchedFiles.size() == 1) {
                                    File matchFile = matchedFiles.get(0);
                                    String completedToken = matchFile.isDirectory()
                                        ? dirPath + matchFile.getName() + "/"
                                        : dirPath + matchFile.getName() + " ";
                                    String completion = completedToken.substring(token.length());
                                    inputBuffer.append(completion);
                                    System.out.print(completion);
                                    System.out.flush();
                                } else if (matchedFiles.size() > 1) {
                                    List<String> fileNames = new ArrayList<>();
                                    for (File file : matchedFiles) fileNames.add(file.getName());
                                    String lcp = findLongestCommonPrefix(fileNames);
                                    if (lcp.length() > prefix.length()) {
                                        String completion = (dirPath + lcp).substring(token.length());
                                        inputBuffer.append(completion);
                                        System.out.print(completion);
                                        System.out.flush();
                                        currentKeyIsTab = false;
                                    } else {
                                        if (!lastKeyWasTab) { System.out.print("\007"); System.out.flush(); }
                                        else {
                                            List<String> formattedMatches = new ArrayList<>();
                                            for (File file : matchedFiles) formattedMatches.add(file.isDirectory() ? file.getName() + "/" : file.getName());
                                            Collections.sort(formattedMatches);
                                            System.out.print("\n");
                                            for (int i = 0; i < formattedMatches.size(); i++) {
                                                System.out.print(formattedMatches.get(i));
                                                if (i < formattedMatches.size() - 1) System.out.print("  ");
                                            }
                                            System.out.print("\n$ " + currentText);
                                            System.out.flush();
                                        }
                                    }
                                } else { System.out.print("\007"); System.out.flush(); }
                            }
                        } else {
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
                                for (String dir : pathEnv.split(File.pathSeparator)) {
                                    File folder = new File(dir);
                                    if (folder.exists() && folder.isDirectory()) {
                                        File[] files = folder.listFiles();
                                        if (files != null) {
                                            for (File file : files) {
                                                if (file.getName().startsWith(currentText) && file.canExecute()) candidatesSet.add(file.getName());
                                            }
                                        }
                                    }
                                }
                            }

                            List<String> candidates = new ArrayList<>(candidatesSet);
                            Collections.sort(candidates);

                            if (candidates.size() == 1) {
                                String completion = (candidates.get(0) + " ").substring(currentText.length());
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
                                    if (!lastKeyWasTab) { System.out.print("\007"); System.out.flush(); }
                                    else {
                                        System.out.print("\n");
                                        for (int i = 0; i < candidates.size(); i++) {
                                            System.out.print(candidates.get(i));
                                            if (i < candidates.size() - 1) System.out.print("  ");
                                        }
                                        System.out.print("\n$ " + currentText);
                                        System.out.flush();
                                    }
                                }
                            } else { System.out.print("\007"); System.out.flush(); }
                        }
                    } else { System.out.print("\007"); System.out.flush(); }
                } else {
                    inputBuffer.append(c);
                    System.out.print(c);
                    System.out.flush();
                }

                lastKeyWasTab = currentKeyIsTab;
            }

            String input = inputBuffer.toString().trim();
            if (input.isEmpty()) continue;

            List<String> rawArgsList = parseArguments(input);
            if (rawArgsList.isEmpty()) continue;

            String redirectOutFile = null;
            boolean appendOut = false;
            String redirectErrFile = null;
            boolean appendErr = false;
            List<String> argsList = new ArrayList<>();

            for (int i = 0; i < rawArgsList.size(); i++) {
                String arg = rawArgsList.get(i);
                if ((arg.equals(">") || arg.equals("1>")) && i + 1 < rawArgsList.size()) {
                    redirectOutFile = rawArgsList.get(++i); appendOut = false;
                } else if ((arg.equals(">>") || arg.equals("1>>")) && i + 1 < rawArgsList.size()) {
                    redirectOutFile = rawArgsList.get(++i); appendOut = true;
                } else if (arg.equals("2>") && i + 1 < rawArgsList.size()) {
                    redirectErrFile = rawArgsList.get(++i); appendErr = false;
                } else if (arg.equals("2>>") && i + 1 < rawArgsList.size()) {
                    redirectErrFile = rawArgsList.get(++i); appendErr = true;
                } else {
                    argsList.add(arg);
                }
            }

            if (argsList.isEmpty()) continue;

            boolean isBackgroundJob = false;
            if (argsList.get(argsList.size() - 1).equals("&")) {
                isBackgroundJob = true;
                argsList.remove(argsList.size() - 1);
            }

            if (argsList.isEmpty()) continue;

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

                if (command.equals("exit")) {
                    break;

                } else if (command.equals("echo")) {
                    StringBuilder sb = new StringBuilder();
                    for (int i = 1; i < argsList.size(); i++) {
                        sb.append(argsList.get(i));
                        if (i < argsList.size() - 1) sb.append(" ");
                    }
                    System.out.print(sb.toString() + "\n");

                } else if (command.equals("pwd")) {
                    System.out.print(currentDir.getAbsolutePath() + "\n");

                } else if (command.equals("cd")) {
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
                            System.out.print("cd: " + targetPath + ": No such file or directory\n");
                        }
                    } catch (Exception e) {
                        System.out.print("cd: " + targetPath + ": No such file or directory\n");
                    }

                } else if (command.equals("type")) {
                    if (argsList.size() > 1) {
                        String arg = argsList.get(1);
                        if (arg.equals("exit") || arg.equals("echo") || arg.equals("type") ||
                            arg.equals("pwd") || arg.equals("cd") || arg.equals("complete") || arg.equals("jobs")) {
                            System.out.print(arg + " is a shell builtin\n");
                        } else {
                            String fullPath = getPath(arg);
                            if (fullPath != null) System.out.print(arg + " is " + fullPath + "\n");
                            else System.out.print(arg + ": not found\n");
                        }
                    }

                } else if (command.equals("complete")) {
                    if (argsList.size() > 2) {
                        String actionFlag = argsList.get(1);
                        if (actionFlag.equals("-p")) {
                            String cmdTarget = argsList.get(2);
                            if (completionRegistry.containsKey(cmdTarget)) {
                                System.out.print("complete -C '" + completionRegistry.get(cmdTarget) + "' " + cmdTarget + "\n");
                            } else {
                                System.out.print("complete: " + cmdTarget + ": no completion specification\n");
                            }
                        } else if (actionFlag.equals("-C") && argsList.size() > 3) {
                            completionRegistry.put(argsList.get(3), argsList.get(2));
                        } else if (actionFlag.equals("-r")) {
                            completionRegistry.remove(argsList.get(2));
                        }
                    }

                } else if (command.equals("jobs")) {
                    // First mark completed jobs
                    for (Job job : jobList) {
                        if (!job.process.isAlive()) {
                            job.status = "Done";
                        }
                    }
                    
                    // Sort jobs by job number for consistent output
                    List<Job> sortedJobs = new ArrayList<>(jobList);
                    sortedJobs.sort((a, b) -> Integer.compare(a.jobNumber, b.jobNumber));
                    
                    // Print all jobs (running and done) in order
                    for (Job job : sortedJobs) {
                        char marker;
                        if (job.jobNumber == currentJobNumber) {
                            marker = '+';
                        } else if (job.jobNumber == previousJobNumber) {
                            marker = '-';
                        } else {
                            marker = ' ';
                        }
                        String statusField = String.format("%-24s", job.status);
                        String jobLine = "[" + job.jobNumber + "]" + marker + "  " + statusField;
                        if (job.status.equals("Running")) {
                            jobLine += job.command + " &";
                        } else {
                            jobLine += job.command;
                        }
                        originalOut.print(jobLine + "\n");
                    }
                    
                    // Remove done jobs from the list
                    List<Job> jobsToRemove = new ArrayList<>();
                    for (Job job : jobList) {
                        if (job.status.equals("Done")) {
                            jobsToRemove.add(job);
                        }
                    }
                    jobList.removeAll(jobsToRemove);
                    
                    // Update current/previous if needed
                    boolean removedCurrent = jobsToRemove.stream().anyMatch(j -> j.jobNumber == currentJobNumber);
                    boolean removedPrevious = jobsToRemove.stream().anyMatch(j -> j.jobNumber == previousJobNumber);
                    
                    if (removedCurrent) {
                        currentJobNumber = previousJobNumber;
                        previousJobNumber = -1;
                    }
                    
                    if (removedPrevious && !removedCurrent) {
                        // Previous job was removed, find new previous (most recent job not equal to current)
                        int newPrevious = -1;
                        for (Job job : jobList) {
                            if (job.jobNumber != currentJobNumber && job.jobNumber > newPrevious) {
                                newPrevious = job.jobNumber;
                            }
                        }
                        previousJobNumber = newPrevious;
                    }
                    
                    originalOut.flush();

                } else {
                    String executablePath = getPath(command);
                    if (executablePath != null) {
                        try {
                            ProcessBuilder pb = new ProcessBuilder(argsList);
                            pb.directory(currentDir);

                            if (redirectOutFile != null) {
                                pb.redirectOutput(appendOut
                                    ? ProcessBuilder.Redirect.appendTo(new File(redirectOutFile))
                                    : ProcessBuilder.Redirect.to(new File(redirectOutFile)));
                            } else {
                                pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                            }

                            if (redirectErrFile != null) {
                                pb.redirectError(appendErr
                                    ? ProcessBuilder.Redirect.appendTo(new File(redirectErrFile))
                                    : ProcessBuilder.Redirect.to(new File(redirectErrFile)));
                            } else {
                                pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                            }

                            pb.redirectInput(ProcessBuilder.Redirect.INHERIT);
                            Process process = pb.start();

                            if (isBackgroundJob) {
                                int jobNum = jobCounter++;
                                String cmdString = String.join(" ", argsList);
                                jobList.add(new Job(jobNum, process.pid(), cmdString, process));
                                previousJobNumber = currentJobNumber;
                                currentJobNumber = jobNum;
                                originalOut.print("[" + jobNum + "] " + process.pid() + "\n");
                                originalOut.flush();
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

    private static String findLongestCommonPrefix(List<String> strings) {
        if (strings == null || strings.isEmpty()) return "";
        String prefix = strings.get(0);
        for (int i = 1; i < strings.size(); i++) {
            while (strings.get(i).indexOf(prefix) != 0) {
                prefix = prefix.substring(0, prefix.length() - 1);
                if (prefix.isEmpty()) return "";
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
                if (i + 1 < input.length()) { i++; currentArg.append(input.charAt(i)); hasChars = true; }
            } else if (c == '\\' && inDoubleQuotes) {
                if (i + 1 < input.length()) {
                    char nextChar = input.charAt(i + 1);
                    if (nextChar == '"' || nextChar == '\\' || nextChar == '$' || nextChar == '`') { i++; currentArg.append(nextChar); }
                    else currentArg.append(c);
                    hasChars = true;
                } else { currentArg.append(c); hasChars = true; }
            } else if (c == '\'' && !inDoubleQuotes) { inSingleQuotes = !inSingleQuotes; hasChars = true; }
            else if (c == '"' && !inSingleQuotes) { inDoubleQuotes = !inDoubleQuotes; hasChars = true; }
            else if (c == ' ' && !inSingleQuotes && !inDoubleQuotes) {
                if (hasChars) { result.add(currentArg.toString()); currentArg.setLength(0); hasChars = false; }
            } else { currentArg.append(c); hasChars = true; }
        }
        if (hasChars) result.add(currentArg.toString());
        return result;
    }

    private static String getPath(String command) {
        String pathEnv = System.getenv("PATH");
        if (pathEnv == null) return null;
        for (String directory : pathEnv.split(File.pathSeparator)) {
            File file = new File(directory, command);
            if (file.exists() && file.canExecute()) return file.getAbsolutePath();
        }
        return null;
    }

    /**
     * Checks all background jobs for completion and displays done jobs.
     * Only displays done jobs that haven't been shown yet (tracked in shownDoneJobs).
     * Removes all done jobs from jobList.
     */
    private static void reapJobs(PrintStream out, boolean printDone) {
        // Mark completed jobs
        for (Job job : jobList) {
            if (!job.process.isAlive()) {
                job.status = "Done";
            }
        }
        
        // Collect jobs to remove
        List<Job> jobsToRemove = new ArrayList<>();
        
        for (Job job : jobList) {
            if (job.status.equals("Done")) {
                // Display this done job only if it hasn't been shown yet
                if (printDone && !shownDoneJobs.contains(job.jobNumber)) {
                    char marker;
                    if (job.jobNumber == currentJobNumber) {
                        marker = '+';
                    } else if (job.jobNumber == previousJobNumber) {
                        marker = '-';
                    } else {
                        marker = ' ';
                    }
                    String statusField = String.format("%-24s", job.status);
                    out.print("[" + job.jobNumber + "]" + marker + "  " + statusField + job.command + "\n");
                    out.flush();
                    shownDoneJobs.add(job.jobNumber);
                }
                jobsToRemove.add(job);
            }
        }
        
        // Remove all done jobs from the job list
        jobList.removeAll(jobsToRemove);
        
        // After removing done jobs, update current/previous if needed
        // If current job was removed, current becomes previous, previous becomes -1
        boolean removedCurrent = jobsToRemove.stream().anyMatch(j -> j.jobNumber == currentJobNumber);
        boolean removedPrevious = jobsToRemove.stream().anyMatch(j -> j.jobNumber == previousJobNumber);
        
        if (removedCurrent) {
            currentJobNumber = previousJobNumber;
            previousJobNumber = -1;
        }
        
        if (removedPrevious && !removedCurrent) {
            // Previous job was removed, find new previous (most recent job not equal to current)
            int newPrevious = -1;
            for (Job job : jobList) {
                if (job.jobNumber != currentJobNumber && job.jobNumber > newPrevious) {
                    newPrevious = job.jobNumber;
                }
            }
            previousJobNumber = newPrevious;
        }
    }
}