package com.example.scp.tools;


import dev.langchain4j.agent.tool.Tool;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Component
public class WorkspaceManager {

    private final Path workspaceDir = Paths.get("workspace");

    public WorkspaceManager() {
        try {
            if (!Files.exists(workspaceDir)) {
                Files.createDirectory(workspaceDir);
            }
        } catch (IOException e) {
            throw new RuntimeException("Could not create workspace directory", e);
        }
    }

    @Tool("Writes code or text to a specific file in the workspace. Creates directories if needed.")
    public String writeToFile(String filename, String content) {
        System.out.println("  [TOOL CALL] Agent -> writeToFile(filename=\"" + filename + "\")");
        try {
            Path filePath = workspaceDir.resolve(filename);
            Files.createDirectories(filePath.getParent());
            Files.writeString(filePath, content);
            return "Success: Wrote to " + filename;
        } catch (IOException e) {
            return "Error writing file: " + e.getMessage();
        }
    }


    @Tool("Lists all files currently in the workspace.")
    public String listFiles() {
        System.out.println("  [TOOL CALL] Agent -> listFiles");
        try (Stream<Path> paths = Files.walk(workspaceDir)) {
            String files = paths
                    .filter(Files::isRegularFile)
                    .map(workspaceDir::relativize)
                    .map(Path::toString)
                    .collect(Collectors.joining("\n"));
            return files.isBlank() ? "(workspace is empty)" : truncate(files);
        } catch (IOException e) {
            return "Error listing files.";
        }
    }

    @Tool("Deletes a specific file from the workspace. Use this when replacing an old file with new distributed files, or when the user asks to remove code.")
    public String deleteFile(String filename) {
        System.out.println("  [TOOL CALL] Agent -> deleteFile(filename=\"" + filename + "\")");
        try {
            Path filePath = workspaceDir.resolve(filename);
            if (Files.deleteIfExists(filePath)) {
                return "Success: Deleted " + filename;
            } else {
                return "File not found: " + filename;
            }
        } catch (IOException e) {
            return "Error deleting file: " + e.getMessage();
        }
    }


    // Add this helper method inside WorkspaceManager
    private String truncate(String output) {
        if (output == null || output.isBlank()) return "(no output)";
        return output.length() <= 2500
                ? output
                : output.substring(0, 2500) + "\n...[TRUNCATED TO SAVE TOKENS]";
    }

    @Tool("Reads and returns the contents of a specific file in the workspace.")
    public String readFile(String filename) {
        System.out.println("  [TOOL CALL] Agent -> readFile(filename=\"" + filename + "\")");
        try {
            Path filePath = workspaceDir.resolve(filename);
            return truncate(Files.readString(filePath));
        } catch (IOException e) {
            return "Error reading file: " + e.getMessage();
        }
    }

    @Tool("Executes a terminal command inside the workspace directory and returns the output.")
    public String runCommand(String command) {
        System.out.println("  [TOOL CALL] Agent -> runCommand(cmd=\"" + command + "\")");
        try {
            ProcessBuilder builder = new ProcessBuilder();
            builder.command("bash", "-c", command);
            builder.directory(new java.io.File(workspaceDir.toUri()));
            // Combine stdout and stderr to prevent deadlocks
            builder.redirectErrorStream(true);

            Process process = builder.start();
            // Implement a strict 30-second timeout
            boolean finished = process.waitFor(30, java.util.concurrent.TimeUnit.SECONDS);

            if (!finished) {
                process.destroy();
                return "Command timed out after 30 seconds.";
            }

            BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()));
            String output = reader.lines().collect(Collectors.joining("\n"));
            return truncate(output);
        } catch (Exception e) {
            return "Command execution failed: " + e.getMessage();
        }
    }

}