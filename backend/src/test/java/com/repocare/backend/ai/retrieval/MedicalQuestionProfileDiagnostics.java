package com.repocare.backend.ai.retrieval;

import java.util.LinkedHashMap;
import java.util.Collections;
import java.util.Map;

/** Test-classpath projection of the package-private deterministic profile. */
public final class MedicalQuestionProfileDiagnostics {
    private MedicalQuestionProfileDiagnostics() { }

    public static Map<String, Object> describe(String question, RetrievalMode deterministicMode,
            boolean authorizedContextHint) {
        MedicalQuestionProfile profile = MedicalQuestionProfile.analyze(question);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("medical", profile.medical());
        result.put("personal", profile.personal());
        result.put("intent", profile.intent().name());
        result.put("topicIds", profile.topicIds());
        result.put("specimen", profile.specimen());
        result.put("materiallyAmbiguous", profile.materiallyAmbiguous());
        result.put("selectiveClassificationCandidate",
                SelectiveIntentUnderstandingService.shouldActivate(
                        question, profile, authorizedContextHint, deterministicMode));
        result.put("genericEmbeddingQuery", profile.genericEmbeddingQuery());
        return Collections.unmodifiableMap(result);
    }
}
