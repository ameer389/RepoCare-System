package com.repocare.backend.ai.embedding;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class RagBenchmarkRunnerTests {

    @Test
    void inventoryIsTheExactLockedSixtyOneCodeSnapshot() {
        List<RagBenchmarkRunner.InventoryRow> rows = RagBenchmarkRunner.loadInventory();
        assertThat(rows).hasSize(61);
        assertThat(count(rows, RagBenchmarkRunner.InventoryRow::panel)).containsExactlyInAnyOrderEntriesOf(Map.of(
                "CBC", 23L,
                "LFT", 12L,
                "KFT", 13L,
                "LIPID_PROFILE", 8L,
                "BLOOD_GLUCOSE", 5L));
        assertThat(rows.stream().map(row -> row.panel() + ":" + row.code())).doesNotHaveDuplicates();
        assertThat(rows).allSatisfy(row -> {
            assertThat(row.code()).isNotBlank();
            assertThat(row.displayName()).isNotBlank();
            assertThat(row.acceptedAliases()).isNotBlank();
            assertThat(row.standardStatus()).isIn("SOURCE_SUPPORTED", "SOURCE_NOT_FOUND", "SOURCE_AMBIGUOUS");
            assertThat(row.interpretiveStatus()).isIn("SOURCE_SUPPORTED", "SOURCE_NOT_FOUND", "SOURCE_AMBIGUOUS");
            assertThat(row.evidenceNote()).isNotBlank();
        });
    }

    @Test
    void datasetHasCompleteCoverageAndASealedHoldout() {
        List<RagBenchmarkRunner.BenchmarkCase> cases = RagBenchmarkRunner.loadCases();
        List<RagBenchmarkRunner.InventoryRow> inventory = RagBenchmarkRunner.loadInventory();
        assertThat(cases).hasSizeBetween(120, 180);
        assertThat(cases.stream().map(RagBenchmarkRunner.BenchmarkCase::questionId)).doesNotHaveDuplicates();
        assertThat(cases.stream().filter(RagBenchmarkRunner.BenchmarkCase::isHoldout)).hasSize(30);
        assertThat(cases.stream().map(RagBenchmarkRunner.BenchmarkCase::language).collect(Collectors.toSet()))
                .contains("EN", "AR", "AR_SA", "MIXED");
        for (RagBenchmarkRunner.InventoryRow row : inventory) {
            assertThat(cases).as("coverage for %s", row.code()).anySatisfy(c ->
                    assertThat(Set.of(c.biomarkerCode().split("\\|"))).contains(row.code()));
        }
        assertThat(cases).allSatisfy(c -> {
            assertThat(c.question()).isNotBlank();
            assertThat(c.expectedBehavior()).isNotBlank();
            assertThat(c.expectedRetrievalMode()).isIn("NONE", "MAYO_ONLY", "PERSONAL_ONLY", "HYBRID");
            assertThat(c.goldVerificationStatus()).isIn("VERIFIED", "AMBIGUOUS", "SYNTHETIC",
                    "NOT_APPLICABLE", "NOT_VERIFIED");
        });
    }

    @Test
    void offlineRunExposesRawAndSelectedCandidatesWithoutAnyCloudConfiguration() {
        RagBenchmarkRunner.BenchmarkReport report = RagBenchmarkRunner.runOffline(RagBenchmarkRunner.loadCases());
        assertThat(report.mode()).isEqualTo("OFFLINE");
        assertThat(report.totalQuestions()).isEqualTo(120);
        assertThat(report.routingDenominator()).isEqualTo(120);
        // Six verified alias/intent defects fixed; ambiguous and legacy gold mismatches remain visible.
        assertThat(report.routingCorrect()).isEqualTo(115);
        assertThat(report.candidateFixtureCases()).isEqualTo(21);
        assertThat(report.evidenceEvaluated()).isEqualTo(21);
        assertThat(report.cases()).filteredOn(RagBenchmarkRunner.CaseResult::evidenceEvaluated)
                .allMatch(RagBenchmarkRunner.CaseResult::evidenceCorrect);
        assertThat(report.hitAt5().denominator()).isPositive();
        assertThat(report.cases()).allSatisfy(result -> {
            assertThat(result.questionProfile()).containsKeys("medical", "personal", "intent", "topicIds",
                    "materiallyAmbiguous", "genericEmbeddingQuery");
            assertThat(result.classification()).isIn("PASS", "ROUTING_FAILURE", "OFFLINE_ROUTING_ONLY",
                    "EVIDENCE_SELECTION_FAILURE", "CANDIDATE_RETRIEVAL_FAILURE", "EXPECTED_SAFE_ABSTENTION");
        });
        assertThat(result(report, "REG-GLU-FAST-PREP").rawCandidates()).extracting(row -> row.get("testId"))
                .containsExactly("FGHTP");
        assertThat(result(report, "REG-GLU-FAST-PREP").selectedCandidates()).isEmpty();
        assertThat(result(report, "REG-CREAT-SERUM").selectedCandidates()).extracting(row -> row.get("testId"))
                .containsExactly("CRTS1");
        assertThat(result(report, "REG-ANC-PCT").selectedCandidates()).extracting(row -> row.get("testId"))
                .containsExactly("CBC");
    }

    @Test
    void developmentActivationCoversEveryIncorrectRouteWithoutClassifyingEverything() {
        var report = RagBenchmarkRunner.runOffline(RagBenchmarkRunner.loadCases());
        var development = report.cases().stream().filter(result -> !result.holdout()).toList();
        var incorrect = development.stream().filter(result -> !result.routingCorrect()).toList();
        var correct = development.stream().filter(RagBenchmarkRunner.CaseResult::routingCorrect).toList();

        assertThat(development).hasSize(90);
        assertThat(incorrect).hasSize(2).allMatch(this::classificationCandidate);
        // Stored facts no longer need semantic classification just because their wording is clinical.
        for (String id : List.of("PERSONAL-ALT-VALUE", "PERSONAL-FLAG", "PERSONAL-MISSING")) {
            assertThat(result(report, id).routingCorrect()).isTrue();
            assertThat(classificationCandidate(result(report, id))).isFalse();
        }
        assertThat(correct.stream().filter(this::classificationCandidate)).hasSize(1)
                .extracting(RagBenchmarkRunner.CaseResult::questionId).containsExactly("REG-CREAT-AMB");
        assertThat(correct.stream().filter(result -> !classificationCandidate(result))).hasSize(87);
        for (String id : List.of("DEV-CBC-MCV", "DEV-LFT-AGR", "DEV-LIPID-CHR", "HYBRID-LDL-SA")) {
            assertThat(result(report, id).routingCorrect()).as(id).isTrue();
            assertThat(classificationCandidate(result(report, id))).as(id).isFalse();
        }
    }

    private boolean classificationCandidate(RagBenchmarkRunner.CaseResult result) {
        return Boolean.TRUE.equals(result.questionProfile().get("selectiveClassificationCandidate"));
    }

    @Test
    void syntheticFixturesExerciseBothSourcesOfEvidenceAndKnownNegativeCategories() {
        var cases = RagBenchmarkRunner.loadCases();
        assertThat(cases).anySatisfy(c -> {
            assertThat(c.expectedSourceDocuments()).contains("STANDARD");
            assertThat(c.expectedSections()).contains("SPECIMEN_REQUIREMENTS");
        }).anySatisfy(c -> {
            assertThat(c.expectedSourceDocuments()).contains("INTERPRETIVE");
            assertThat(c.expectedSections()).containsAnyOf("CLINICAL_INFORMATION", "INTERPRETATION");
        });
        assertThat(cases).anyMatch(c -> c.expectedBehavior().contains("DO_NOT_ACCEPT_FGHTP"))
                .anyMatch(c -> c.expectedBehavior().contains("DO_NOT_SUBSTITUTE_TOTAL"))
                .anyMatch(c -> c.expectedBehavior().contains("PRESERVE_GT_NOT_EQUAL"))
                .anyMatch(c -> c.expectedBehavior().contains("OWNERSHIP_REJECTION"));
    }

    @Test
    void controlledLiveModeStopsBeforeCredentialsOrCloudWithoutExactApproval() {
        assertThatThrownBy(() -> RagBenchmarkRunner.runLive(RagBenchmarkRunner.loadCases(), Map.of(), Map.of()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Live benchmark requires explicit read-only r2 approval.");
    }

    private static RagBenchmarkRunner.CaseResult result(RagBenchmarkRunner.BenchmarkReport report, String id) {
        return report.cases().stream().filter(result -> result.questionId().equals(id)).findFirst().orElseThrow();
    }

    private static <T> Map<String, Long> count(List<T> values, Function<T, String> classifier) {
        return values.stream().collect(Collectors.groupingBy(classifier, Collectors.counting()));
    }
}
