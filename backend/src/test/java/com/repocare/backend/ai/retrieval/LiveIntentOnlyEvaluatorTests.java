package com.repocare.backend.ai.retrieval;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import org.junit.jupiter.api.Test;

class LiveIntentOnlyEvaluatorTests {

    @Test
    void historicalManualBatchRetainsTenCasesButOnlyThreeStillNeedClassification() {
        assertThat(LiveIntentOnlyEvaluator.caseCount()).isEqualTo(10);
        // Five previously novel bilingual/catalog questions now resolve without a classifier call.
        assertThat(LiveIntentOnlyEvaluator.activationCandidateCount()).isEqualTo(3);
    }

    @Test
    void finalTargetedBatchContainsOnlyOriginalDisagreementsAndCapsAllHttpAttemptsAtThree() {
        assertThat(LiveIntentOnlyEvaluator.finalThreeCaseCount()).isEqualTo(3);
        assertThat(LiveIntentOnlyEvaluator.finalThreeCaseIds()).containsExactly(
                "AMBIGUOUS_CREATININE", "SYNTHETIC_FOLLOW_UP", "MIXED_SAUDI_PERSONAL");
        assertThat(LiveIntentOnlyEvaluator.finalThreeActivationCandidateCount()).isLessThanOrEqualTo(3);
        assertThat(LiveIntentOnlyEvaluator.finalThreeMaximumHttpRequests()).isEqualTo(3);
    }

    @Test
    void finalFollowupModeReusesOnlyTheOriginalScenarioAndCapsAllHttpAttemptsAtOne() {
        assertThat(LiveIntentOnlyEvaluator.finalFollowupCaseCount()).isEqualTo(1);
        assertThat(LiveIntentOnlyEvaluator.finalFollowupCaseIds()).containsExactly("SYNTHETIC_FOLLOW_UP");
        assertThat(LiveIntentOnlyEvaluator.finalFollowupQuestionForTest()).isEqualTo("What about AST?");
        assertThat(LiveIntentOnlyEvaluator.finalFollowupContextTypeForTest()).isEqualTo("HEALTH_SUMMARY");
        assertThat(LiveIntentOnlyEvaluator.finalFollowupActivationCandidateCount()).isEqualTo(1);
        assertThat(LiveIntentOnlyEvaluator.finalFollowupMaximumHttpRequests()).isEqualTo(1);
        assertThat(LiveIntentOnlyEvaluator.finalFollowupReportFileName())
                .isEqualTo("final-followup-one.json");
    }

    @Test
    void serializedResultContractPreservesSafeReasonAndFallbackDistinction() throws Exception {
        Class<?> result = Class.forName(LiveIntentOnlyEvaluator.class.getName() + "$Result");
        assertThat(Arrays.stream(result.getRecordComponents()).map(component -> component.getName()))
                .contains("validationStage", "safeRejectionReason", "rejectionField",
                        "responseNormalization",
                        "executionDisposition", "proposedIntent", "validatedIntent",
                        "deterministicFallbackIntent", "backendContextDependency",
                        "backendMaterialAmbiguity", "backendCanonicalIdentities",
                        "effectivePersonalRequested", "effectiveMayoRequested",
                        "effectiveClarificationRequired", "backendReconciliationApplied")
                .doesNotContain("rawOutput", "apiKey", "personalContext");
    }

    @Test
    void oneCallCanaryContractRecordsFenceNormalizationWithoutRawOutput() throws Exception {
        Class<?> report = Class.forName(LiveIntentShapeCanary.class.getName() + "$CanaryReport");
        assertThat(Arrays.stream(report.getRecordComponents()).map(component -> component.getName()))
                .contains("validationStage", "safeRejectionReason", "structuralDetail", "responseNormalization")
                .doesNotContain("rawOutput", "question", "apiKey");
    }
}
