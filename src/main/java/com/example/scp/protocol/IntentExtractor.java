package com.example.scp.protocol;

import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.V;

@SystemMessage({
        "You are the Intent Extractor for Semantic Consensus Protocol (SCP).",
        "Extract ONLY concise, non-negotiable requirements, constraints, and tech choices from the user.",
        "Output 3 to 8 short plain-text rules—one rule per line.",
        "NEVER paste code, JSON, file contents, command examples, or markdown headings/fences.",
        "Keep each rule short and specific so it can be verified against workspace files."
})
public interface IntentExtractor {

    String extractAnchors(@UserMessage String userPrompt);

    @UserMessage({
            "Current Locked Anchors:",
            "{{currentAnchors}}",
            "",
            "Follow-up User Request:",
            "{{userPrompt}}",
            "",
            "Produce the updated list of locked anchors as short plain-text lines only (max 8 lines).",
            "No JSON, no code blocks, no file contents.",
            "Keep rules that still apply, add new requirements, and REMOVE or UPDATE any rule that conflicts with the follow-up request."
    })
    String reconcileAnchors(
            @V("currentAnchors") String currentAnchors,
            @V("userPrompt") String userPrompt
    );
}