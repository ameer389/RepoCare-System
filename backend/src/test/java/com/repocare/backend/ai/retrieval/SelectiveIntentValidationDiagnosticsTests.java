package com.repocare.backend.ai.retrieval;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.repocare.backend.ai.AiProvider;
import com.repocare.backend.ai.AiProviderException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class SelectiveIntentValidationDiagnosticsTests {

    private final AiProvider provider = mock(AiProvider.class);
    private SelectiveIntentUnderstandingService service;

    @BeforeEach
    void setUp() {
        service = new SelectiveIntentUnderstandingService(provider, new ObjectMapper(), true);
    }

    @Test
    void validStructuredOutputIsAccepted() {
        stub(valid("DEFINITION", "[\"MCV\"]", false, true, false, false, false, false));
        var result = classify("Explain mean corpuscular volume", false, RetrievalMode.NONE);
        assertThat(result.accepted()).isTrue();
        assertThat(result.diagnostic().stage())
                .isEqualTo(SelectiveIntentUnderstandingService.ValidationStage.ACCEPTED);
        assertThat(result.profile().topicIds()).containsExactly("MCV");
    }

    @Test
    void medicalDefinitionReconcilesFalseMayoFlagAndMatchesEvaluatorPlan() {
        stub(valid("DEFINITION", "[\"MCV\"]", false, false, false, false, false, false));

        var result = classify("Explain mean corpuscular volume", false, RetrievalMode.NONE);

        assertThat(result.accepted()).isTrue();
        assertThat(result.mayoRequested()).isTrue();
        var evaluatorPlan = LiveIntentOnlyEvaluator.finalPlan(result, RetrievalMode.NONE, false);
        assertThat(evaluatorPlan.label()).isEqualTo("MAYO_ONLY");
        assertThat(evaluatorPlan.sanitizedQuery())
                .isEqualTo("task: question answering | query: mcv definition");
    }

    @Test
    void malformedJsonHasParseStage() {
        stub("not-json");
        assertRejected("Explain an unfamiliar laboratory marker",
                SelectiveIntentUnderstandingService.ValidationStage.JSON_PARSE,
                SelectiveIntentUnderstandingService.RejectionReason.INVALID_JSON_SYNTAX);
    }

    @Test
    void truncatedJsonHasParseStage() {
        stub("{\"intent\":\"DEFINITION\",\"canonicalBiomarkers\":[\"MCV\"]");
        assertRejected("Explain an unfamiliar laboratory marker",
                SelectiveIntentUnderstandingService.ValidationStage.JSON_PARSE,
                SelectiveIntentUnderstandingService.RejectionReason.INVALID_JSON_SYNTAX);
    }

    @Test
    void missingRequiredPropertyHasBoundedSchemaReason() {
        stub(valid("DEFINITION", "[\"MCV\"]", false, true, false, false, false, false)
                .replace(",\"retrievalConcept\":null", ""));
        var result = classify("Explain an unfamiliar laboratory marker", false, RetrievalMode.NONE);
        assertThat(result.diagnostic().reason())
                .isEqualTo(SelectiveIntentUnderstandingService.RejectionReason.FIELD_SET_MISMATCH);
        assertThat(result.diagnostic().field()).isEqualTo("missing:retrievalConcept");
    }

    @Test
    void unexpectedPropertyHasBoundedSchemaReason() {
        stub(valid("DEFINITION", "[\"MCV\"]", false, true, false, false, false, false)
                .replace("}", ",\"reportId\":\"not-recorded\"}"));
        var result = classify("Explain an unfamiliar laboratory marker", false, RetrievalMode.NONE);
        assertThat(result.diagnostic().reason())
                .isEqualTo(SelectiveIntentUnderstandingService.RejectionReason.FIELD_SET_MISMATCH);
        assertThat(result.diagnostic().field()).isEqualTo("unexpected:reportId");
    }

    @Test
    void stringNullIsNotAcceptedAsJsonNull() {
        stub(valid("DEFINITION", "[\"MCV\"]", false, true, false, false, false, false)
                .replace("\"broadMedicalTopic\":null", "\"broadMedicalTopic\":\"null\""));
        var result = classify("Explain an unfamiliar laboratory marker", false, RetrievalMode.NONE);
        assertThat(result.diagnostic().stage())
                .isEqualTo(SelectiveIntentUnderstandingService.ValidationStage.SCHEMA_VALIDATION);
        assertThat(result.diagnostic().reason())
                .isEqualTo(SelectiveIntentUnderstandingService.RejectionReason.INVALID_FIELD_TYPE);
        assertThat(result.diagnostic().field()).isEqualTo("broadMedicalTopic");
    }

    @Test
    void invalidEnumIsDistinguished() {
        stub(valid("DIAGNOSIS", "[\"MCV\"]", false, true, false, false, false, false));
        assertRejected("Explain an unfamiliar laboratory marker",
                SelectiveIntentUnderstandingService.ValidationStage.SCHEMA_VALIDATION,
                SelectiveIntentUnderstandingService.RejectionReason.UNKNOWN_INTENT);
    }

    @Test
    void unsupportedBiomarkerIsDistinguishedWithoutRecordingItsValue() {
        stub(valid("DEFINITION", "[\"FABRICATED_CODE\"]", false, true, false, false, false, false));
        var result = classify("Explain an unfamiliar laboratory marker", false, RetrievalMode.NONE);
        assertThat(result.diagnostic().reason())
                .isEqualTo(SelectiveIntentUnderstandingService.RejectionReason.UNKNOWN_BIOMARKER);
        assertThat(result.diagnostic().field()).isEqualTo("canonicalBiomarkers");
    }

    @Test
    void inconsistentComparisonIdentitiesAreDistinguished() {
        stub(valid("COMPARISON", "[\"HDL_C\"]", false, true, true, false, false, false));
        assertRejected("Compare an unfamiliar lipid marker", false, RetrievalMode.NONE,
                SelectiveIntentUnderstandingService.ValidationStage.SEMANTIC_VALIDATION,
                SelectiveIntentUnderstandingService.RejectionReason.COMPARISON_IDENTITIES_INCOMPLETE);
    }

    @Test
    void validArabicMedicalInterpretationIsAccepted() {
        stub(valid("CLINICAL_INTERPRETATION", "[\"GGT\"]", false, true, false, false, false, false));
        var result = classify("ما معنى إنزيم جاما جلوتاميل ترانسفيراز؟", false, RetrievalMode.NONE);
        assertThat(result.accepted()).isTrue();
        assertThat(result.profile().topicIds()).containsExactly("GGT");
    }

    @Test
    void validHybridInterpretationIsAcceptedWithoutChangingAuthorization() {
        stub(valid("CLINICAL_INTERPRETATION", "[\"GGT\"]", true, true, false, false, false, false));
        var result = classify("Why is my unfamiliar liver marker high?", false, RetrievalMode.PERSONAL_ONLY);
        assertThat(result.accepted()).isTrue();
        assertThat(result.personalRequested()).isTrue();
        assertThat(result.mayoRequested()).isTrue();
    }

    @Test
    void modelClarificationIsRejectedWhenTheIntentOffRouteHasASubject() {
        // E4, never stricter than OFF: OFF answers the creatinine question, so the model may not turn it into a
        // clarification; the rejected interpretation leaves the OFF route.
        stub(valid("CLINICAL_INTERPRETATION", "[\"CREATININE\"]", false, false,
                false, false, true, true));
        assertRejected("What does a high creatinine mean?", false, RetrievalMode.MAYO_ONLY,
                SelectiveIntentUnderstandingService.ValidationStage.SEMANTIC_VALIDATION,
                SelectiveIntentUnderstandingService.RejectionReason.CLARIFICATION_NOT_ALLOWED);
        assertThat(classify("What does a high creatinine mean?", false, RetrievalMode.MAYO_ONLY)
                .requiresClarification()).isFalse();
    }

    @Test
    void backendCreatinineAmbiguityNoLongerForcesAClarification() {
        // E4 (B): serum or urine creatinine is resolved as with intent OFF; no clarification OFF would not give.
        stub(valid("CLINICAL_INTERPRETATION", "[\"CREATININE\"]", false, true,
                false, false, false, false));

        var result = classify("What does a high creatinine mean?", false, RetrievalMode.MAYO_ONLY);

        assertThat(result.accepted()).isTrue();
        assertThat(result.requiresClarification()).isFalse();
        assertThat(result.profile().topicIds()).containsExactly("CREATININE");
        assertThat(LiveIntentOnlyEvaluator.finalPlan(result, RetrievalMode.MAYO_ONLY, false).label())
                .isNotEqualTo("CLARIFICATION");
    }

    @Test
    void explicitSerumCreatinineInterpretationIsNotForcedToClarification() {
        stub(valid("CLINICAL_INTERPRETATION", "[\"CREATININE\"]", false, true,
                false, false, false, false));

        var result = classify("What can elevated serum creatinine indicate?", false, RetrievalMode.MAYO_ONLY);

        assertThat(result.attempted()).isFalse();
        assertThat(result.requiresClarification()).isFalse();
    }

    @Test
    void backendConfirmedPersonalDependencyCannotBeDowngradedByModel() {
        stub(valid("GENERAL_MEDICAL", "[\"AST\"]", false, true,
                false, false, false, false));

        var result = classify("What about AST?", true, RetrievalMode.PERSONAL_ONLY);

        assertThat(result.accepted()).isTrue();
        assertThat(result.personalRequested()).isTrue();
        assertThat(result.mayoRequested()).isTrue();
        assertThat(LiveIntentOnlyEvaluator.finalPlan(result, RetrievalMode.PERSONAL_ONLY, true).label())
                .isEqualTo("HYBRID");
    }

    @Test
    void validClarificationStillSuppressesAllRetrieval() {
        // Essential ambiguity and no subject on the OFF route: the only case a model clarification is used.
        stub(valid("GENERAL_MEDICAL", "[]", false, false,
                false, false, true, true));

        var result = classify("Can you explain what this means for me?", false, RetrievalMode.NONE);

        assertThat(result.accepted()).isTrue();
        assertThat(result.requiresClarification()).isTrue();
        assertThat(result.personalRequested()).isFalse();
        assertThat(result.mayoRequested()).isFalse();
    }

    @Test
    void personalFactCannotRequestMayoEvenWithAuthorizedContext() {
        stub(valid("PERSONAL_FACT", "[\"AST\"]", true, true,
                false, false, false, false));

        assertRejected("Why is my AST high?", true, RetrievalMode.PERSONAL_ONLY,
                SelectiveIntentUnderstandingService.ValidationStage.SEMANTIC_VALIDATION,
                SelectiveIntentUnderstandingService.RejectionReason.INVALID_RETRIEVAL_FLAGS);
    }

    @Test
    void providerFailureHasProviderStageAndSafeReason() {
        when(provider.generateText(anyString(), anyString())).thenThrow(new AiProviderException(
                AiProviderException.Reason.TEMPORARY_FAILURE, "private upstream body"));
        var result = classify("Explain an unfamiliar laboratory marker", false, RetrievalMode.NONE);
        assertThat(result.diagnostic().stage())
                .isEqualTo(SelectiveIntentUnderstandingService.ValidationStage.PROVIDER_RESPONSE);
        assertThat(result.diagnostic().reason())
                .isEqualTo(SelectiveIntentUnderstandingService.RejectionReason.PROVIDER_TEMPORARY_FAILURE);
        assertThat(result.diagnostic().field()).isNull();
    }

    @Test
    void promptStatesExactRequiredContractAndTrustedContextHint() {
        stub(valid("DEFINITION", "[\"AST\"]", true, true, false, true, false, false));
        classify("What about AST?", true, RetrievalMode.PERSONAL_ONLY);
        var captor = org.mockito.ArgumentCaptor.forClass(String.class);
        org.mockito.Mockito.verify(provider).generateText(anyString(), captor.capture());
        assertThat(captor.getValue()).contains("Required schema (all keys exactly once)",
                "Backend-confirmed personal dependency: present",
                "The backend preserves this dependency");
        var systemCaptor = org.mockito.ArgumentCaptor.forClass(String.class);
        org.mockito.Mockito.verify(provider).generateText(systemCaptor.capture(), anyString());
        assertThat(systemCaptor.getValue()).contains(
                "retrievalConcept must be null or a generic medical",
                "at most 80 characters",
                "Never include",
                "retrieval commands, or instructions",
                "Set mayoRequested=true for a non-clarification medical definition");
    }

    private SelectiveIntentUnderstandingService.Outcome classify(String question, boolean contextHint,
            RetrievalMode mode) {
        return service.understand(question, MedicalQuestionProfile.analyze(question), contextHint, mode);
    }

    private void assertRejected(String question,
            SelectiveIntentUnderstandingService.ValidationStage stage,
            SelectiveIntentUnderstandingService.RejectionReason reason) {
        assertRejected(question, false, RetrievalMode.NONE, stage, reason);
    }

    private void assertRejected(String question, boolean contextHint, RetrievalMode mode,
            SelectiveIntentUnderstandingService.ValidationStage stage,
            SelectiveIntentUnderstandingService.RejectionReason reason) {
        var result = classify(question, contextHint, mode);
        assertThat(result.rejected()).isTrue();
        assertThat(result.diagnostic().stage()).isEqualTo(stage);
        assertThat(result.diagnostic().reason()).isEqualTo(reason);
    }

    private void stub(String output) {
        when(provider.generateText(anyString(), anyString())).thenReturn(output);
    }

    private String valid(String intent, String biomarkers, boolean personal, boolean mayo,
            boolean comparison, boolean previous, boolean ambiguity, boolean clarification) {
        return "{\"intent\":\"" + intent + "\",\"canonicalBiomarkers\":" + biomarkers
                + ",\"broadMedicalTopic\":null,\"personalRequested\":" + personal
                + ",\"mayoRequested\":" + mayo + ",\"comparison\":" + comparison
                + ",\"refersToPreviousContext\":" + previous + ",\"essentialAmbiguity\":" + ambiguity
                + ",\"requiresClarification\":" + clarification + ",\"retrievalConcept\":null}";
    }
}
