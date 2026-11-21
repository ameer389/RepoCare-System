package com.repocare.backend.ai.retrieval;

import java.util.List;

/** Internal snapshot of existing retrieval decisions; never authorizes resource access. */
public record ResponseQuestionDecision(List<String> canonicalCodes, String evidenceIntent,
        String purpose, boolean explanationRequested) {
    public ResponseQuestionDecision { canonicalCodes = List.copyOf(canonicalCodes); }

    static ResponseQuestionDecision from(MedicalQuestionProfile profile) {
        return new ResponseQuestionDecision(List.copyOf(profile.canonicalBiomarkers()), profile.intent().name(),
                profile.purpose().name(), profile.explanationRequested());
    }
}
