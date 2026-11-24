package com.repocare.backend.firebase.document;

import java.util.List;

/**
 * Internal, optional scope of one USER chat message: what the turn was resolved to, so a short follow-up in the same
 * session can reuse it. Never returned to the client. Older messages have no scope (null).
 *
 * @param contextType   the context the turn was scoped to (GENERAL, MEDICAL_REPORT, REPORT_INSIGHT, SENSOR_READING, ...)
 * @param contextId     a reportId, stored only when it passed the ownership check in that turn; otherwise null
 * @param canonicalCodes canonical chat biomarker codes the turn was about (at most four)
 * @param sourceType    the personal source that answered (MEDICAL_REPORT, HEALTH_SUMMARY, SENSOR_READING, ...) or NONE
 * @param purpose       the answer route (STORED_FACT, PERSONAL_INTERPRETATION, FULL_REPORT_SUMMARY, CLARIFICATION, ...)
 * @param nameLookup    true when the message text was the name of one of the user's reports (Q7b): that text never
 *                      reaches an AI provider, not even as later conversation context. False for other new messages;
 *                      null only for messages stored before the marker existed.
 */
public record ChatTurnScopeDocument(String contextType, String contextId, List<String> canonicalCodes,
        String sourceType, String purpose, Boolean nameLookup) {
    public ChatTurnScopeDocument {
        canonicalCodes = canonicalCodes == null ? List.of() : List.copyOf(canonicalCodes);
    }

    public ChatTurnScopeDocument(String contextType, String contextId, List<String> canonicalCodes,
            String sourceType, String purpose) {
        this(contextType, contextId, canonicalCodes, sourceType, purpose, null);
    }

    /** True only for a message marked as a typed report name. */
    public boolean reportNameTurn() {
        return Boolean.TRUE.equals(nameLookup);
    }
}
