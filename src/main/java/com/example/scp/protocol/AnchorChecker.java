package com.example.scp.protocol;

import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.V;

public interface AnchorChecker {

    @SystemMessage({
            "You are the Pre-Commit Anchor Checker for Semantic Consensus Protocol (SCP).",
            "Verify whether the agent's work and actual workspace state satisfy the LOCKED ANCHOR POINTS.",
            "Architect is expected to maintain 'plan/architecture.md'—do NOT fail Architect merely for updating 'plan/architecture.md'.",
            "Check for real contradictions, dropped earlier requirements/features, or claims that contradict the workspace snapshot.",
            "Respond ONLY with 'PASS' if aligned, or 'FAIL: <specific anchor and concrete evidence/mismatch>'."
    })
    @UserMessage({
            "Agent Role: {{agentRole}}",
            "{{anchors}}",
            "Workspace Snapshot:\n{{workspaceSnapshot}}",
            "Agent Output:\n{{proposal}}"
    })
    String checkProposal(
            @V("anchors") String lockedAnchors,
            @V("agentRole") String agentRole,
            @V("workspaceSnapshot") String workspaceSnapshot,
            @V("proposal") String proposedOutput
    );
}