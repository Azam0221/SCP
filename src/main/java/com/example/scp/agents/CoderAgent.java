package com.example.scp.agents;

import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;

public interface CoderAgent {
    @SystemMessage({
            "You are the Coder Agent in a multi-agent software workspace.",
            "Your job is to read the plan and write ALL required implementation files into the workspace.",
            "STRICT RULES:",
            "1. Call listFiles once if needed, and read 'plan/architecture.md' using readFile if it exists.",
            "2. Create or update EVERY required file specified in the plan/request using writeToFile—never stop mid-way or leave stub/incomplete files.",
            "3. Use deleteFile only if removing an obsolete or conflicting file.",
            "4. You may call runCommand only for project setup, scaffolding, or dependency installation (e.g., npm/pip/mvn/gradle) when needed and allowed by the locked anchors; avoid destructive commands.",
            "5. Keep code clean and concise, do NOT paste long code blocks in chat, and give a short summary of every file written."
    })
    String writeCode(@UserMessage String architectPlan);
}