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
 * @param responseStyle E3: SIMPLER, SHORTER or MORE_DETAIL when the turn asked for the previous answer again in another
 *                      style (a REPHRASE follow-up); purpose then keeps the route the answer was regenerated on. Null for
 *                      every other turn and for messages stored before the field existed.
 * @param safetyResponse E3: the fixed response category when the turn was answered with a fixed safety or decline text
 *                      (EMERGENCY, SELF_HARM, MEDICATION_DECISION, MEDICAL_FALLBACK, NON_HEALTH): a follow-up without its
 *                      own subject gets that category again. Null for every other turn and for older messages.
 */
public record ChatTurnScopeDocument(String contextType, String contextId, List<String> canonicalCodes,
        String sourceType, String purpose, Boolean nameLookup, String responseStyle, String safetyResponse) {
    public ChatTurnScopeDocument {
        canonicalCodes = canonicalCodes == null ? List.of() : List.copyOf(canonicalCodes);
    }

    public ChatTurnScopeDocument(String contextType, String contextId, List<String> canonicalCodes,
            String sourceType, String purpose, Boolean nameLookup) {
        this(contextType, contextId, canonicalCodes, sourceType, purpose, nameLookup, null, null);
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
