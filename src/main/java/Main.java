import java.io.File;
import java.io.InputStream;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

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
        Map<String, String> completionRegistry = new HashMap<>();
        List<BackgroundJob> backgroundJobs = new ArrayList<>();

        try {
            ProcessBuilder pb = new ProcessBuilder("/bin/sh", "-c", "stty -echo -icanon min 1 < /dev/tty");
            pb.start().waitFor();
        } catch (Exception e) {}

        InputStream in = System.in;

        while (true) {
            reapJobsBeforePrompt(backgroundJobs);
            System.out.print("$ ");
            System.out.flush();

            StringBuilder inputBuffer = new StringBuilder();
            while (true) {
                int readByte = in.read();
                if (readByte == -1) break;
                char c = (char) readByte;
                if (c == '\n' || c == '\r') {
                    System.out.print("\n");
                    break;
                } else if (c == '\b' || readByte == 127) {
                    if (inputBuffer.length() > 0) {
                        inputBuffer.deleteCharAt(inputBuffer.length() - 1);
                        System.out.print("\b \b");
                    }
                } else {
                    inputBuffer.append(c);
                    System.out.print(c);
                }
                System.out.flush();
            }

            String input = inputBuffer.toString().trim();
            if (input.isEmpty()) continue;

            // Pipeline Handling
            if (input.contains("|")) {
                String[] pipeSegments = input.split("\\|");
                List<ProcessBuilder> builders = new ArrayList<>();
                for (String segment : pipeSegments) {
                    List<String> cmdArgs = parseArguments(segment.trim());
                    if (!cmdArgs.isEmpty()) {
                        builders.add(new ProcessBuilder(cmdArgs).directory(currentDir));
                    }
                }
                try {
                    List<Process> pipeline = ProcessBuilder.startPipeline(builders);
                    for (Process p : pipeline) p.waitFor();
                } catch (Exception e) {
                    System.out.print("pipeline error: " + e.getMessage() + "\n");
                }
                continue;
            }

            List<String> cmdArgs = parseArguments(input);
            boolean isBackground = false;
            if (cmdArgs.get(cmdArgs.size() - 1).equals("&")) {
                isBackground = true;
                cmdArgs.remove(cmdArgs.size() - 1);
            }

            String command = cmdArgs.get(0);
            if (isBuiltin(command)) {
                currentDir = executeBuiltin(command, cmdArgs, currentDir, completionRegistry, backgroundJobs, input, originalOut);
            } else {
                String executablePath = getPath(command);
                if (executablePath != null) {
                    try {
                        ProcessBuilder pb = new ProcessBuilder(cmdArgs).directory(currentDir);
                        pb.redirectInput(ProcessBuilder.Redirect.INHERIT);
                        pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                        pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                        Process process = pb.start();
                        if (isBackground) {
                            int nextJob = backgroundJobs.size() + 1;
                            backgroundJobs.add(new BackgroundJob(nextJob, process.pid(), input, process));
                            System.out.print("[" + nextJob + "] " + process.pid() + "\n");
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
        }
    }

    private static boolean isBuiltin(String command) {
        return command.equals("exit") || command.equals("echo") || command.equals("pwd") || 
               command.equals("cd") || command.equals("type") || command.equals("complete") || command.equals("jobs");
    }

    private static File executeBuiltin(String command, List<String> args, File currentDir, Map<String, String> reg, List<BackgroundJob> jobs, String input, PrintStream origOut) throws Exception {
        if (command.equals("exit")) System.exit(0);
        else if (command.equals("echo")) {
            for (int i = 1; i < args.size(); i++) System.out.print(args.get(i) + (i == args.size() - 1 ? "" : " "));
            System.out.print("\n");
        } else if (command.equals("pwd")) System.out.print(currentDir.getAbsolutePath() + "\n");
        else if (command.equals("cd")) {
            File target = new File(args.size() > 1 ? args.get(1) : System.getenv("HOME"));
            if (target.exists() && target.isDirectory()) currentDir = target.getCanonicalFile();
            else System.out.print("cd: " + args.get(1) + ": No such file or directory\n");
        }
        return currentDir;
    }

    private static void reapJobsBeforePrompt(List<BackgroundJob> jobs) {
        jobs.removeIf(job -> {
            if (job.process != null && !job.process.isAlive()) {
                String cmd = job.commandString.endsWith(" &") ? job.commandString.substring(0, job.commandString.length() - 2) : job.commandString;
                System.out.print("[" + job.jobNumber + "]+  Done                 " + cmd + "\n");
                return true;
            }
            return false;
        });
    }

    private static List<String> parseArguments(String input) {
        List<String> result = new ArrayList<>();
        StringBuilder sb = new StringBuilder();
        boolean inQuotes = false;
        for (char c : input.toCharArray()) {
            if (c == '\'' || c == '"') inQuotes = !inQuotes;
            else if (c == ' ' && !inQuotes) {
                if (sb.length() > 0) { result.add(sb.toString()); sb.setLength(0); }
            } else sb.append(c);
        }
        if (sb.length() > 0) result.add(sb.toString());
        return result;
    }

    private static String getPath(String command) {
        for (String dir : System.getenv("PATH").split(File.pathSeparator)) {
            File f = new File(dir, command);
            if (f.exists() && f.canExecute()) return f.getAbsolutePath();
        }
        return null;
    }
}