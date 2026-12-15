package com.example.scp;

import com.example.scp.agents.ArchitectAgent;
import com.example.scp.agents.CoderAgent;
import com.example.scp.agents.TesterAgent;
import com.example.scp.protocol.AnchorChecker;
import com.example.scp.protocol.AnchorStore;
import com.example.scp.protocol.ConsensusResult;
import com.example.scp.protocol.IntentExtractor;
import com.example.scp.tools.FileWorkspaceTools;
import com.example.scp.tools.WorkspaceManager;
import dev.langchain4j.memory.chat.MessageWindowChatMemory;
import dev.langchain4j.model.chat.ChatLanguageModel;
import dev.langchain4j.service.AiServices;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

import java.util.Arrays;
import java.util.List;
import java.util.Scanner;
import java.util.stream.Collectors;

@SpringBootApplication
public class ScpApplication {

    private static final long STEP_PAUSE_MS = 6000L;

    public static void main(String[] args) {
        SpringApplication.run(ScpApplication.class, args);
    }

    @Bean
    public CommandLineRunner runCli(
            ChatLanguageModel chatLanguageModel,
            WorkspaceManager workspace,
            FileWorkspaceTools fileTools,
            AnchorStore anchorStore
    ) {
        return args -> {
            Scanner scanner = new Scanner(System.in);

            System.out.println("Initializing 3-Agent SCP Pipeline (Architect, Coder, Tester)...");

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
                    .tools(workspace)
                    .build();

            TesterAgent testerAgent = AiServices.builder(TesterAgent.class)
                    .chatLanguageModel(chatLanguageModel)
                    .chatMemory(testerMemory)
                    .tools(workspace)
                    .build();

            IntentExtractor intentExtractor = AiServices.builder(IntentExtractor.class)
                    .chatLanguageModel(chatLanguageModel)
                    .build();

            AnchorChecker anchorChecker = AiServices.builder(AnchorChecker.class)
                    .chatLanguageModel(chatLanguageModel)
                    .build();

            System.out.println("Pipeline ready. Type your prompt below (or 'exit' to quit).");

            boolean firstPrompt = true;

            while (true) {
                System.out.print("\nUser > ");
                String userPrompt = scanner.nextLine().trim();

                if (userPrompt.equalsIgnoreCase("exit")) {
                    anchorStore.clear();
                    System.out.println("Shutting down CLI...");
                    break;
                }
                if (userPrompt.isEmpty()) {
                    continue;
                }


                final String currentAnchorsSnapshot = anchorStore.formatForPrompt();
                final boolean isFirstTurn = firstPrompt;

                String extractedRaw = runWithRetry("IntentExtractor", null, () ->
                        isFirstTurn
                                ? intentExtractor.extractAnchors(userPrompt)
                                : intentExtractor.reconcileAnchors(currentAnchorsSnapshot, userPrompt)
                );

                if (extractedRaw != null && !extractedRaw.isBlank()) {
                    List<String> anchors = Arrays.stream(extractedRaw.split("\\R+"))
                            .map(line -> line.replaceFirst("^\\s*([-*•]|\\d+[.)])\\s*", "").trim())
                            .filter(line -> !line.isBlank() && !line.startsWith("```"))
                            .limit(8)
                            .collect(Collectors.toList());
                    anchorStore.setAnchors(anchors);
                    firstPrompt = false;

                } else if (firstPrompt) {
                    anchorStore.setAnchors(List.of(userPrompt));
                    firstPrompt = false;
                }

                System.out.println("\n" + anchorStore.formatForPrompt());
                pause(STEP_PAUSE_MS);

                String anchorsBlock = anchorStore.formatForPrompt();

                String precedenceNote = "\nNote: Current LOCKED ANCHOR POINTS take precedence over earlier conflicting instructions from previous turns.";

                // Step 1: Architect
                String planSummary = runWithRetry("Architect", architectMemory,
                        () -> architectAgent.plan(anchorsBlock
                                + precedenceNote
                                + "\n\nRead existing plan/architecture.md first if present and preserve full project context while incorporating this request."
                                + "\nUser Request: " + userPrompt));
                if (planSummary != null) {
                    ConsensusResult planCheck = verifyAgainstAnchors(anchorChecker, anchorStore, workspace, "Architect", planSummary);
                    if (!planCheck.approved()) {
                        System.out.println("\n[AnchorChecker REJECTED Architect] " + planCheck.reason());
                        pause(STEP_PAUSE_MS);
                        planSummary = runWithRetry("Architect-Fix", architectMemory,
                                () -> architectAgent.plan(anchorsBlock
                                        + "\n\nYour previous plan violated a locked anchor: " + planCheck.reason()
                                        + "\nRevise the plan strictly following the locked anchors.\nUser Request: " + userPrompt));
                    }
                    if (planSummary != null) {
                        System.out.println("\nArchitect > " + planSummary);
                    }
                }
                pause(STEP_PAUSE_MS);

                // Step 2: Coder
                String coderPrompt = anchorsBlock
                        + "\n\nOriginal Request: " + userPrompt
                        + "\nArchitect Summary: " + (planSummary != null ? planSummary : "Read plan/architecture.md if present.")
                        + "\nWrite or update ALL required files completely with no missing files or stubs, then summarize every file created/updated." + precedenceNote;
                String codeSummary = runWithRetry("Coder", coderMemory,
                        () -> coderAgent.writeCode(coderPrompt));
                if (codeSummary != null) {
                    ConsensusResult codeCheck = verifyAgainstAnchors(anchorChecker, anchorStore, workspace, "Coder", codeSummary);
                    if (!codeCheck.approved()) {
                        System.out.println("\n[AnchorChecker REJECTED Coder] " + codeCheck.reason());
                        pause(STEP_PAUSE_MS);
                        codeSummary = runWithRetry("Coder-AnchorFix", coderMemory,
                                () -> coderAgent.writeCode(anchorsBlock
                                        + "\n\nYour previous code/output violated a locked anchor: " + codeCheck.reason()
                                        + "\nFix the files so they strictly follow all locked anchors.\nOriginal Request: " + userPrompt));
                    }
                    if (codeSummary != null) {
                        System.out.println("\nCoder > " + codeSummary);
                    }
                }
                pause(STEP_PAUSE_MS);

                // Step 3: Tester
                if (codeSummary != null) {
                    // Step 3: Tester
                    String testerPrompt = anchorsBlock
                            + precedenceNote
                            + "\n\nVerify the workspace files against Original Request: " + userPrompt
                            + "\nCoder Summary: " + codeSummary
                            + "\nList any missing files, broken references, or drift clearly.";
                    String testReport = runWithRetry("Tester", testerMemory,
                            () -> testerAgent.verify(testerPrompt));
                    if (testReport != null) {
                        System.out.println("\nTester > " + testReport);
                    }

                    // Step 4: Bounded 1-pass Tester -> Coder fix step only if issues are reported
                    if (testReport != null && !testReport.isBlank() && hasIssuesReported(testReport)) {
                        pause(STEP_PAUSE_MS);
                        String fixPrompt = anchorsBlock
                                + precedenceNote
                                + "\n\nAddress any missing files, bugs, or issues reported by Tester below:\n"
                                + testReport
                                + "\nOriginal Request: " + userPrompt;
                        String fixSummary = runWithRetry("Coder-Fix", coderMemory,
                                () -> coderAgent.writeCode(fixPrompt));
                        if (fixSummary != null) {
                            System.out.println("\nCoder (Fix Pass) > " + fixSummary);
                        }
                    }
                }
            }

            scanner.close();
        };
    }

    private boolean hasIssuesReported(String testReport) {
        String lower = testReport.toLowerCase();
        if (lower.contains("no issues") || lower.contains("no missing files") || lower.contains("all checks passed")) {
            return false;
        }
        return lower.contains("missing")
                || lower.contains("broken")
                || lower.contains("drift")
                || lower.contains("error")
                || lower.contains("bug")
                || lower.contains("violat");
    }

    @FunctionalInterface
    interface AgentStep {
        String execute();
    }

    private String runWithRetry(String role, MessageWindowChatMemory memory, AgentStep step) {
        int attempts = 0;
        while (attempts < 3) {
            try {
                attempts++;
                System.out.println("\n[" + role + "] working...");
                return step.execute();
            } catch (Exception e) {
                String chainText = collectThrowableMessages(e);
                String lower = chainText.toLowerCase();

                if (chainText.contains("429")) {
                    System.out.println("\n[" + role + "] Rate limit (429). Cooling down 15s & retrying...");
                    pause(15000);
                } else if (chainText.contains("503")) {
                    System.out.println("\n[" + role + "] Model overloaded (503). Cooling down 15s & retrying...");
                    pause(15000);
                } else if (lower.contains("timeout") || lower.contains("timed out")) {
                    System.out.println("\n[" + role + "] Timeout. Cooling down 8s & retrying...");
                    pause(8000);
                } else if (chainText.contains("400") || lower.contains("invalid_argument")) {
                    if (memory != null) {
                        memory.clear();
                    }
                    System.out.println("\n[" + role + "] Invalid turn history (400). Memory cleared, cooling down 5s & retrying...");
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

    private String collectThrowableMessages(Throwable throwable) {
        StringBuilder sb = new StringBuilder();
        Throwable current = throwable;
        while (current != null) {
            sb.append(current.getClass().getSimpleName()).append(": ");
            if (current.getMessage() != null) {
                sb.append(current.getMessage()).append(" ");
            }
            current = current.getCause();
        }
        return sb.toString();
    }

    private ConsensusResult verifyAgainstAnchors(
            AnchorChecker anchorChecker,
            AnchorStore anchorStore,
            WorkspaceManager workspace,
            String agentRole,
            String proposal
    ) {
        if (anchorStore.getLockedAnchors().isEmpty() || proposal == null || proposal.isBlank()) {
            return ConsensusResult.pass();
        }
        String snapshot = buildWorkspaceSnapshot(workspace);
        String raw = runWithRetry("AnchorChecker-" + agentRole, null,
                () -> anchorChecker.checkProposal(anchorStore.formatForPrompt(), agentRole, snapshot, proposal));
        if (raw == null || raw.isBlank()) {
            return ConsensusResult.pass();
        }

        String trimmed = raw.trim();
        if (trimmed.toUpperCase().startsWith("FAIL")) {
            String reason = trimmed.replaceFirst("(?i)^FAIL\\s*:?\\s*", "").trim();
            return ConsensusResult.fail(reason.isEmpty() ? "Violated locked anchor point" : reason);
        }
        return ConsensusResult.pass();
    }

    private void pause(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        }
    }

    private String buildWorkspaceSnapshot(WorkspaceManager workspace) {
        StringBuilder sb = new StringBuilder();
        String fileList = workspace.listFiles();
        sb.append("Workspace files:\n").append(fileList).append("\n");

        String archPlan = workspace.readFile("plan/architecture.md");
        if (archPlan != null && !archPlan.startsWith("Error reading file")) {
            sb.append("\n--- plan/architecture.md ---\n")
                    .append(archPlan.length() > 1500 ? archPlan.substring(0, 1500) + "\n...[TRUNCATED]" : archPlan)
                    .append("\n");
        }

        if (fileList != null && !fileList.startsWith("(") && !fileList.startsWith("Error")) {
            for (String relPath : fileList.split("\\R+")) {
                String trimmed = relPath.trim();
                if (trimmed.isBlank()
                        || trimmed.contains("node_modules/")
                        || trimmed.contains(".git/")
                        || trimmed.contains("target/")
                        || trimmed.contains("dist/")
                        || trimmed.contains("build/")
                        || trimmed.contains("__pycache__/")) {
                    continue;
                }
                if (sb.length() >= 5000) {
                    sb.append("\n...[SNAPSHOT CAP REACHED]");
                    break;
                }
                String content = workspace.readFile(trimmed);
                if (content != null && !content.startsWith("Error reading file")) {
                    String snippet = content.length() > 1200
                            ? content.substring(0, 1200) + "\n...[TRUNCATED]"
                            : content;
                    sb.append("\n--- ").append(trimmed).append(" ---\n").append(snippet).append("\n");
                }
            }
        }
        return sb.toString();
    }

}