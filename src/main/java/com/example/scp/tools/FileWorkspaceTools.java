package com.example.scp.tools;

import dev.langchain4j.agent.tool.Tool;
import org.springframework.stereotype.Component;

@Component
public class FileWorkspaceTools {

    private final WorkspaceManager workspaceManager;

    public FileWorkspaceTools(WorkspaceManager workspaceManager) {
        this.workspaceManager = workspaceManager;
    }

    @Tool("Writes code or text to a specific file in the workspace. Creates directories if needed.")
    public String writeToFile(String filename, String content) {
        return workspaceManager.writeToFile(filename, content);
    }

    @Tool("Lists all files currently in the workspace.")
    public String listFiles() {
        return workspaceManager.listFiles();
    }

    @Tool("Reads and returns the contents of a specific file in the workspace.")
    public String readFile(String filename) {
        return workspaceManager.readFile(filename);
    }

    @Tool("Deletes a specific file from the workspace when replacing an obsolete file or removing unwanted code.")
    public String deleteFile(String filename) {
        return workspaceManager.deleteFile(filename);
    }
}