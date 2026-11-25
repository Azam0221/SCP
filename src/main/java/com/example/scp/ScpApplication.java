package com.example.scp;

import com.example.scp.agents.ArchitectAgent;
import com.example.scp.agents.CoderAgent;
import com.example.scp.agents.TesterAgent;
import com.example.scp.tools.FileWorkspaceTools;
import com.example.scp.tools.WorkspaceManager;
import dev.langchain4j.memory.chat.MessageWindowChatMemory;
import dev.langchain4j.model.chat.ChatLanguageModel;
import dev.langchain4j.service.AiServices;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import java.util.Scanner;

@SpringBootApplication
public class ScpApplication {

    public static void main(String[] args) {
        SpringApplication.run(ScpApplication.class, args);
    }

    @Bean
    public CommandLineRunner runCli(
            ChatLanguageModel chatLanguageModel,
            WorkspaceManager workspace,
            FileWorkspaceTools fileTools
    ) {
        return args -> {
            Scanner scanner = new Scanner(System.in);

            System.out.println("Initializing 3-Agent Baseline (Architect, Coder, Tester)...");

            MessageWindowChatMemory architectMemory = MessageWindowChatMemory.withMaxMessages(20);
            MessageWindowChatMemory coderMemory = MessageWindowChatMemory.withMaxMessages(30);
            MessageWindowChatMemory testerMemory = MessageWindowChatMemory.withMaxMessages(30);

            ArchitectAgent architectAgent = AiServices.builder(ArchitectAgent.class)
                    .chatLanguageModel(chatLanguageModel)
                    .chatMemory(architectMemory)
                    .tools(fileTools)
                    .build();

            CoderAgent coderAgent = AiServices.builder(CoderAgent.class)
                    .chatLanguageModel(chatLanguageModel)
                    .chatMemory(coderMemory)
                    .tools(fileTools)
                    .build();

            TesterAgent testerAgent = AiServices.builder(TesterAgent.class)
                    .chatLanguageModel(chatLanguageModel)
                    .chatMemory(testerMemory)
                    .tools(workspace)
                    .build();

            System.out.println("Pipeline ready. Type your prompt below (or 'exit' to quit).");

            while (true) {
                System.out.print("\nUser > ");
                String userPrompt = scanner.nextLine().trim();

                if (userPrompt.equalsIgnoreCase("exit")) {
                    System.out.println("Shutting down CLI...");
                    break;
                }
                if (userPrompt.isEmpty()) {
                    continue;
                }

                // Step 1: Architect (file tools only, no runCommand)
                String planSummary = runWithRetry("Architect", architectMemory,
                        () -> architectAgent.plan(userPrompt));
                if (planSummary != null) {
                    System.out.println("\nArchitect > " + planSummary);
                }
                pause(4500);

                // Step 2: Coder (file tools only, no runCommand)
                String coderPrompt = "Original Request: " + userPrompt
                        + "\nArchitect Summary: " + (planSummary != null ? planSummary : "Read plan/architecture.md if present.")
                        + "\nWrite ALL required files cleanly in one pass and summarize what you created.";
                String codeSummary = runWithRetry("Coder", coderMemory,
                        () -> coderAgent.writeCode(coderPrompt));
                if (codeSummary != null) {
                    System.out.println("\nCoder > " + codeSummary);
                }
                pause(4500);

                // Step 3: Tester (has WorkspaceManager including runCommand)
                String testerPrompt = "Verify the workspace files against Original Request: " + userPrompt
                        + "\nCoder Summary: " + (codeSummary != null ? codeSummary : "Inspect files in workspace.")
                        + "\nList any missing files, broken references, or drift clearly.";
                String testReport = runWithRetry("Tester", testerMemory,
                        () -> testerAgent.verify(testerPrompt));
                if (testReport != null) {
                    System.out.println("\nTester > " + testReport);
                }

                // Step 4: Bounded 1-pass Tester -> Coder fix step
                if (testReport != null && !testReport.isBlank()) {
                    pause(4500);
                    String fixPrompt = "Address any missing files, bugs, or issues reported by Tester below:\n"
                            + testReport
                            + "\nOriginal Request: " + userPrompt;
                    String fixSummary = runWithRetry("Coder-Fix", coderMemory,
                            () -> coderAgent.writeCode(fixPrompt));
                    if (fixSummary != null) {
                        System.out.println("\nCoder (Fix Pass) > " + fixSummary);
                    }
                }
            }

            scanner.close();
        };
    }

    @FunctionalInterface
    interface AgentStep {
        String execute();
    }

    private String runWithRetry(String role, MessageWindowChatMemory memory, AgentStep step) {
        int attempts = 0;
        while (attempts < 2) {
            try {
                attempts++;
                System.out.println("\n[" + role + "] working...");
                return step.execute();
            } catch (Exception e) {
                String msg = e.getMessage() != null ? e.getMessage() : "";
                String lower = msg.toLowerCase();
                memory.clear();

                if (msg.contains("429")) {
                    System.out.println("\n[" + role + "] Rate limit (429). Cooling down 15s & retrying...");
                    pause(15000);
                } else if (msg.contains("503")) {
                    System.out.println("\n[" + role + "] Model overloaded (503). Cooling down 10s & retrying...");
                    pause(10000);
                } else if (lower.contains("timeout")) {
                    System.out.println("\n[" + role + "] Timeout. Memory cleared, cooling down 5s & retrying...");
                    pause(5000);
                } else {
                    Throwable t = e;
                    while (t != null) {
                        System.out.println("[CAUSE] " + t.getClass().getSimpleName() + ": " + t.getMessage());
                        t = t.getCause();
                    }
                    return null;
                }
            }
        }
        return null;
    }

    private void pause(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        }
    }
}