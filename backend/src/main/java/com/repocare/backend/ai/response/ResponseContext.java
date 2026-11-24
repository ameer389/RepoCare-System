package com.repocare.backend.ai.response;

import java.util.List;

/**
 * Immutable preparation data. No raw source payload or resource identifiers. conversationContext holds at most the
 * last two prior USER/ASSISTANT pairs of the same session, minimized like the question and capped in length; it is
 * untrusted prior conversation, never a source of personal data (only measurements and processedFacts are).
 */
public record ResponseContext(Purpose purpose, Language language, Question question,
        List<Measurement> measurements, List<Fact> processedFacts, List<MayoEvidence> mayoEvidence,
        Coverage coverage, Guidance guidance, Boolean personalDataAvailable, EvidenceSource evidenceSource,
        List<ConversationTurn> conversationContext) {
    public ResponseContext {
        conversationContext = conversationContext == null ? List.of() : List.copyOf(conversationContext);
        measurements = List.copyOf(measurements);
        processedFacts = List.copyOf(processedFacts);
        mayoEvidence = List.copyOf(mayoEvidence);
        // MAYO exactly when approved Mayo evidence is supplied; otherwise general knowledge unless set to NONE.
        if (evidenceSource == null) evidenceSource = mayoEvidence.isEmpty() ? EvidenceSource.GENERAL_KNOWLEDGE : EvidenceSource.MAYO;
        if (mayoEvidence.isEmpty() == (evidenceSource == EvidenceSource.MAYO))
            throw new IllegalArgumentException("Evidence source does not match the supplied evidence.");
    }
    public ResponseContext(Purpose purpose, Language language, Question question, List<Measurement> measurements,
            List<Fact> processedFacts, List<MayoEvidence> mayoEvidence, Coverage coverage, Guidance guidance,
            Boolean personalDataAvailable, EvidenceSource evidenceSource) {
        this(purpose, language, question, measurements, processedFacts, mayoEvidence, coverage, guidance,
                personalDataAvailable, evidenceSource, List.of());
    }
    public ResponseContext(Purpose purpose, Language language, Question question, List<Measurement> measurements,
            List<Fact> processedFacts, List<MayoEvidence> mayoEvidence, Coverage coverage, Guidance guidance,
            Boolean personalDataAvailable) {
        this(purpose, language, question, measurements, processedFacts, mayoEvidence, coverage, guidance,
                personalDataAvailable, null);
    }
    /** personalDataAvailable unknown (null): the model may never claim the user has no data. */
    public ResponseContext(Purpose purpose, Language language, Question question, List<Measurement> measurements,
            List<Fact> processedFacts, List<MayoEvidence> mayoEvidence, Coverage coverage, Guidance guidance) {
        this(purpose, language, question, measurements, processedFacts, mayoEvidence, coverage, guidance, null, null);
    }
    public ResponseContext withPersonalDataAvailable(Boolean available) {
        return new ResponseContext(purpose, language, question, measurements, processedFacts, mayoEvidence, coverage,
                guidance, available, evidenceSource, conversationContext);
    }
    public ResponseContext withEvidenceSource(EvidenceSource source) {
        return new ResponseContext(purpose, language, question, measurements, processedFacts, mayoEvidence, coverage,
                guidance, personalDataAvailable, source, conversationContext);
    }
    public ResponseContext withConversationContext(List<ConversationTurn> turns) {
        return new ResponseContext(purpose, language, question, measurements, processedFacts, mayoEvidence, coverage,
                guidance, personalDataAvailable, evidenceSource, turns);
    }
    /** One minimized prior turn: role USER or ASSISTANT, oldest first. No ids, no stored scope. */
    public record ConversationTurn(String role, String text) { }
    public enum Purpose { STORED_FACT, GENERAL_EXPLANATION, PERSONAL_INTERPRETATION,
        MULTI_RESULT_REQUEST, FULL_REPORT_SUMMARY, CLARIFICATION }
    /**
     * Where the explanation's general knowledge comes from. MAYO: approved Mayo evidence is supplied.
     * GENERAL_KNOWLEDGE: none is supplied; the model gives short, cautious, widely accepted general education.
     * NONE: plain conversation (greetings, questions about the assistant) that needs no health evidence.
     */
    public enum EvidenceSource { MAYO, GENERAL_KNOWLEDGE, NONE }
    public enum AnswerLanguage { AR, EN }
    public record Language(AnswerLanguage answerLanguage, boolean mixedInput) { }
    public record Question(String minimizedCurrentQuestion, List<String> canonicalCodes,
            String resolvedTopic, String evidenceIntent, boolean explanationRequested) {
        public Question { canonicalCodes = List.copyOf(canonicalCodes); }
    }
    public record Measurement(String sourceLabel, String canonicalCode, String displayName,
            String panelType, Double value, String valueComparator, String unit, String referenceRule,
            Double referenceMin, Double referenceMax, String storedFlag, String reportDate,
            String availability) { }
    public record Fact(String sourceLabel, String field, String value, String provenance) { }
    public record MayoEvidence(String label, String sourceDocument, String sourceVersion,
            String testName, String section, int chunkPart, int pageStart, int pageEnd, String text) { }
    public record Coverage(String scope, int totalEligibleRecords, int includedRecords,
            boolean complete, String limitationReason) { }
    public record Guidance(String directness, String lengthClass, List<String> medicalLimitations) {
        public Guidance { medicalLimitations = List.copyOf(medicalLimitations); }
    }
}
