package com.example.scp.protocol;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;

@Component
public class AnchorStore {

    private final List<String> lockedAnchors = new ArrayList<>();

    public synchronized void setAnchors(List<String> newAnchors) {
        lockedAnchors.clear();
        if (newAnchors != null) {
            for (String anchor : newAnchors) {
                if (anchor != null && !anchor.isBlank()) {
                    lockedAnchors.add(anchor.trim());
                }
            }
        }
    }



    /**
     * For follow-up turns: removes old anchors that conflict with incoming rules,
     * then adds or replaces matching prefix anchors.
     */
    public synchronized void applyFollowUpAnchors(List<String> incomingAnchors) {
        if (incomingAnchors == null || incomingAnchors.isEmpty()) {
            return;
        }
        for (String raw : incomingAnchors) {
            if (raw == null || raw.isBlank()) {
                continue;
            }
            addOrOverrideAnchor(raw.trim());
        }
    }

    public synchronized void addOrOverrideAnchor(String anchor) {
        if (anchor == null || anchor.isBlank()) {
            return;
        }
        String cleaned = anchor.trim();
        String lowerNew = cleaned.toLowerCase(Locale.ROOT);

        // 1. Remove old anchors on the same "Key: Value" prefix
        int colonIdx = cleaned.indexOf(':');
        if (colonIdx > 0) {
            String prefix = cleaned.substring(0, colonIdx + 1).toLowerCase(Locale.ROOT);
            lockedAnchors.removeIf(existing -> existing.toLowerCase(Locale.ROOT).startsWith(prefix));
        }

        // 2. Remove old exclusion/stack anchors that contradict the new requirement
        Iterator<String> it = lockedAnchors.iterator();
        while (it.hasNext()) {
            String existingLower = it.next().toLowerCase(Locale.ROOT);
            if (conflicts(existingLower, lowerNew)) {
                it.remove();
            }
        }

        // 3. Avoid exact duplicate lines
        boolean alreadyPresent = lockedAnchors.stream()
                .anyMatch(existing -> existing.equalsIgnoreCase(cleaned));
        if (!alreadyPresent) {
            lockedAnchors.add(cleaned);
        }
    }

    private boolean conflicts(String oldLower, String newLower) {
        boolean newWantsBackend = containsAny(newLower, "backend", "rest api", "server", "database", "sync");
        boolean oldForbidsBackend = containsAny(oldLower, "no external backend", "no backend", "no database", "localstorage only");
        if (newWantsBackend && oldForbidsBackend) {
            return true;
        }

        boolean newWantsChart = containsAny(newLower, "chart", "graph", "analytics", "dashboard");
        boolean oldForbidsChart = containsAny(oldLower, "no extra analytics", "no charts", "do not add extra analytics", "minimal—only");
        if (newWantsChart && oldForbidsChart) {
            return true;
        }

        boolean newWantsAuth = containsAny(newLower, "login", "auth", "authentication", "user account");
        boolean oldForbidsAuth = containsAny(oldLower, "no login", "no auth", "minimal—only");
        return newWantsAuth && oldForbidsAuth;
    }

    private boolean containsAny(String text, String... keywords) {
        for (String kw : keywords) {
            if (text.contains(kw)) {
                return true;
            }
        }
        
        return false;
    }

    public synchronized List<String> getLockedAnchors() {
        return Collections.unmodifiableList(new ArrayList<>(lockedAnchors));
    }

    public synchronized String formatForPrompt() {
        if (lockedAnchors.isEmpty()) {
            return "(No explicit locked anchors extracted)";
        }
        StringBuilder sb = new StringBuilder("LOCKED ANCHOR POINTS (DO NOT VIOLATE):\n");
        for (int i = 0; i < lockedAnchors.size(); i++) {
            sb.append(i + 1).append(". ").append(lockedAnchors.get(i)).append("\n");
        }
        return sb.toString().trim();
    }

    
    public synchronized void clear() {
        lockedAnchors.clear();
    }
}