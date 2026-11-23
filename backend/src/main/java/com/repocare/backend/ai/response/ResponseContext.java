package com.repocare.backend.ai.response;

import java.util.List;

/** Immutable preparation data. No raw source payload, history, or resource identifiers. */
public record ResponseContext(Purpose purpose, Language language, Question question,
        List<Measurement> measurements, List<Fact> processedFacts, List<MayoEvidence> mayoEvidence,
        Coverage coverage, Guidance guidance, Boolean personalDataAvailable) {
    public ResponseContext {
        measurements = List.copyOf(measurements);
        processedFacts = List.copyOf(processedFacts);
        mayoEvidence = List.copyOf(mayoEvidence);
    }
    /** personalDataAvailable unknown (null): the model may never claim the user has no data. */
    public ResponseContext(Purpose purpose, Language language, Question question, List<Measurement> measurements,
            List<Fact> processedFacts, List<MayoEvidence> mayoEvidence, Coverage coverage, Guidance guidance) {
        this(purpose, language, question, measurements, processedFacts, mayoEvidence, coverage, guidance, null);
    }
    public ResponseContext withPersonalDataAvailable(Boolean available) {
        return new ResponseContext(purpose, language, question, measurements, processedFacts, mayoEvidence, coverage,
                guidance, available);
    }
    public enum Purpose { STORED_FACT, GENERAL_EXPLANATION, PERSONAL_INTERPRETATION,
        MULTI_RESULT_REQUEST, FULL_REPORT_SUMMARY, CLARIFICATION }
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
