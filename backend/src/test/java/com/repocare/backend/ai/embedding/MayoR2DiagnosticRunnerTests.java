package com.repocare.backend.ai.embedding;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.repocare.backend.ai.knowledge.mayo.MayoSourceDocument;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoKnowledgeSearchResult;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoVectorKnowledgeRepository;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class MayoR2DiagnosticRunnerTests {

    @Test
    void targetedModeReusesOnlyOriginalThreeCasesAndRequiresSeparateApproval() {
        var mode = MayoR2DiagnosticRunner.mode(new String[]{"selector-retest-3"});
        assertThat(mode.cases()).extracting(MayoR2DiagnosticRunner.DiagnosticCase::id)
                .containsExactly("MCV_DEFINITION", "GGT_DEFINITION", "RDW_CV_DEFINITION");
        for (var c : mode.cases()) assertThat(c).isSameAs(MayoR2DiagnosticRunner.CASES.stream()
                .filter(original -> original.id().equals(c.id())).findFirst().orElseThrow());
        assertThat(mode.maximumCalls()).isEqualTo(3);
        assertThat(mode.reportPath()).isEqualTo(java.nio.file.Path.of(
                "target", "mayo-r2-diagnostic", "selector-retest-three.json"))
                .isNotEqualTo(MayoR2DiagnosticRunner.REPORT);
        assertThatThrownBy(() -> MayoR2DiagnosticRunner.preflight(Map.of("GEMINI_API_KEY", "synthetic",
                MayoR2DiagnosticRunner.APPROVAL_VARIABLE, MayoR2DiagnosticRunner.APPROVAL_VALUE), mode))
                .hasMessageContaining("approval");
        MayoR2DiagnosticRunner.preflight(Map.of("GEMINI_API_KEY", "synthetic",
                mode.approval(), mode.approval()), mode);
        assertThatThrownBy(() -> MayoR2DiagnosticRunner.mode(new String[]{"unknown"}))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void embeddingContextConstructsNoChatPersonalRetrievalOrAiProvider() {
        MayoR2DiagnosticRunner.embeddingContext("synthetic").run(context -> {
            assertThat(context).hasNotFailed().hasSingleBean(EmbeddingProvider.class)
                    .doesNotHaveBean(com.repocare.backend.ai.AiProvider.class)
                    .doesNotHaveBean(com.repocare.backend.ai.retrieval.RetrievalManager.class)
                    .doesNotHaveBean(com.repocare.backend.ai.context.PersonalContextRetrievalService.class);
            assertThat(List.of(context.getBeanDefinitionNames())).noneMatch(name ->
                    name.toLowerCase().matches(".*(anthropic|aichat|personal|ingestion|indexing|migration).*"));
        });
    }

    @Test
    void targetedReportUsesThreeCallsRetainsOutcomesAndExcludesInternalData() throws Exception {
        var provider = mock(EmbeddingProvider.class);
        when(provider.embed(any(String.class))).thenReturn(new EmbeddingResult("synthetic", 1536, new double[1536]));
        var delegate = mock(MayoVectorKnowledgeRepository.class);
        when(delegate.findNearest(any(double[].class), eq(12))).thenReturn(
                List.of(hit("CBC", "Complete Blood Count", "CLINICAL_INFORMATION",
                        "Mean corpuscular volume (MCV) is average red-cell size.")),
                List.of(hit("GGT", "Gamma-Glutamyltransferase (GGT), Serum", "CLINICAL_INFORMATION",
                        "GGT is a liver enzyme.")),
                List.of(hit("CBC", "Complete Blood Count", "CLINICAL_INFORMATION",
                        "Red cell distribution width describes variation in red-cell size.")));
        var report = MayoR2DiagnosticRunner.run(provider, new MayoRetrievalEvaluator.SearchOnlyRepository(delegate),
                MayoR2DiagnosticRunner.Mode.SELECTOR_RETEST_3);
        var queries = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(provider, org.mockito.Mockito.times(3)).embed(queries.capture());
        assertThat(queries.getAllValues()).containsExactly(
                "task: question answering | query: mcv definition",
                "task: question answering | query: ggt definition",
                "task: question answering | query: RDW-CV definition");
        verify(delegate, org.mockito.Mockito.times(3)).findNearest(any(double[].class), eq(12));
        org.mockito.Mockito.verifyNoMoreInteractions(delegate, provider);
        assertThat(report.maximumExpectedGeminiEmbeddingCalls()).isEqualTo(3);
        assertThat(report.actualGeminiEmbeddingCalls()).isEqualTo(3);
        assertThat(report.maximumExpectedFirestoreSearches()).isEqualTo(3);
        assertThat(report.actualFirestoreSearches()).isEqualTo(3);
        assertThat(report.cases()).hasSize(3);
        for (var c : report.cases().subList(0, 2)) {
            assertThat(c.classification()).isEqualTo("SUCCESS");
            assertThat(c.selectedIdentityCoverage()).containsExactlyElementsOf(c.expectedCanonicalIdentities());
            assertThat(c.finalEvidenceCount()).isBetween(1, 5);
            assertThat(c.retrievalOutcome()).isEqualTo("RAW_COMPLETE");
            assertThat(c.selectorOutcome()).isEqualTo("SELECTED_COMPLETE");
            assertThat(c.evidenceAdequacy()).isEqualTo("ADEQUATE");
        }
        var rdw = report.cases().get(2);
        assertThat(rdw.sourceSupportStatus()).isEqualTo("SOURCE_UNSUPPORTED");
        assertThat(rdw.finalEvidenceCount()).isZero();
        assertThat(rdw.rawTop12Candidates()).hasSize(1);
        assertThat(rdw.rawTop12Candidates().get(0).selectorReason()).isEqualTo("BIOMARKER_MISMATCH");
        assertThat(rdw.evidenceAdequacy()).isEqualTo("INADEQUATE_SOURCE_SUPPORT");
        assertThat(new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(report))
                .doesNotContain("internal-not-reported", "chunkId", "contentHash", "documentId", "credentials", "values");
    }

    @Test
    void preflightRequiresExactOptInKeyAndExactlySixCases() {
        assertThatThrownBy(() -> MayoR2DiagnosticRunner.preflight(Map.of("GEMINI_API_KEY", "key")))
                .hasMessageContaining("approval");
        assertThatThrownBy(() -> MayoR2DiagnosticRunner.preflight(Map.of(
                "GEMINI_API_KEY", "key", MayoR2DiagnosticRunner.APPROVAL_VARIABLE, "yes")))
                .hasMessageContaining("approval");
        assertThat(MayoR2DiagnosticRunner.CASES).hasSize(6);
        MayoR2DiagnosticRunner.preflight(Map.of("GEMINI_API_KEY", "key",
                MayoR2DiagnosticRunner.APPROVAL_VARIABLE, MayoR2DiagnosticRunner.APPROVAL_VALUE));
    }

    @Test
    void fixedCasesHaveExactSanitizedQueriesAndOneCombinedMultiQuery() {
        List<String> queries = MayoR2DiagnosticRunner.CASES.stream().map(testCase ->
                com.repocare.backend.ai.retrieval.MayoR2DiagnosticSupport.prepare(testCase.question(),
                        testCase.expectedCanonicalIdentities(), testCase.intent(), testCase.comparison())
                        .sanitizedEmbeddingQuery()).toList();
        assertThat(queries).containsExactly(
                "task: question answering | query: absolute neutrophil count definition",
                "task: question answering | query: RDW-CV definition",
                "task: question answering | query: mcv definition",
                "task: question answering | query: ggt definition",
                "task: question answering | query: fasting glucose patient preparation fasting requirements",
                "task: question answering | query: fasting glucose random glucose definition comparison");
    }

    @Test
    void runUsesSixEmbeddingsSixTop12ReadsAndReportsRawVersusRejected() {
        AtomicInteger embeddings = new AtomicInteger();
        EmbeddingProvider provider = text -> {
            embeddings.incrementAndGet();
            return new EmbeddingResult("synthetic", 1536, new double[1536]);
        };
        MayoVectorKnowledgeRepository repository = mock(MayoVectorKnowledgeRepository.class);
        when(repository.findNearest(any(double[].class), eq(12))).thenReturn(List.of(
                hit("CBC", "Complete Blood Count", "CLINICAL_INFORMATION",
                        "Mean corpuscular volume (MCV) is the average red-cell size.")));

        MayoR2DiagnosticRunner.DiagnosticReport report = MayoR2DiagnosticRunner.run(provider, repository);

        assertThat(embeddings).hasValue(6);
        assertThat(report.actualGeminiEmbeddingCalls()).isEqualTo(6);
        assertThat(report.maximumExpectedGeminiEmbeddingCalls()).isEqualTo(6);
        assertThat(report.collection()).isEqualTo("mayoKnowledgeChunks_r2");
        assertThat(report.firestoreAccess()).isEqualTo("READ_ONLY_VECTOR_SEARCH");
        assertThat(report.anthropicConstructed()).isFalse();
        assertThat(report.finalAnswerGenerated()).isFalse();
        assertThat(report.cases()).hasSize(6);
        assertThat(report.cases().get(2).classification()).isEqualTo("SUCCESS");
        assertThat(report.cases().get(2).rawTop12Candidates().get(0).selectorReason())
                .isEqualTo("ACCEPTED");
        assertThat(report.cases().get(2).retrievalOutcome()).isEqualTo("RAW_COMPLETE");
        assertThat(report.cases().get(2).selectorOutcome()).isEqualTo("SELECTED_COMPLETE");
        assertThat(report.cases().get(2).evidenceAdequacy()).isEqualTo("ADEQUATE");
        assertThat(report.cases().get(5).multiMeasurementStatus()).isEqualTo("MULTI_MISSING");
        verify(repository, org.mockito.Mockito.times(6)).findNearest(any(double[].class), eq(12));
    }

    @Test
    void sourceTruthSelectorOutcomeAndAdequacyRemainIndependent() {
        EmbeddingProvider provider = text -> new EmbeddingResult("synthetic", 1536, new double[1536]);
        MayoVectorKnowledgeRepository repository = mock(MayoVectorKnowledgeRepository.class);
        AtomicInteger reads = new AtomicInteger();
        when(repository.findNearest(any(double[].class), eq(12))).thenAnswer(invocation ->
                reads.incrementAndGet() == 2 ? List.of(hit("CBC", "Complete Blood Count",
                        "CLINICAL_INFORMATION",
                        "RDW-CV is the coefficient of variation of red cell distribution width.")) : List.of());

        MayoR2DiagnosticRunner.CaseReport rdw = MayoR2DiagnosticRunner.run(provider, repository).cases().get(1);

        assertThat(rdw.sourceSupportStatus()).isEqualTo("SOURCE_UNSUPPORTED");
        assertThat(rdw.finalEvidenceCount()).isEqualTo(1);
        assertThat(rdw.classification()).isEqualTo("SOURCE_UNSUPPORTED");
        assertThat(rdw.retrievalOutcome()).isEqualTo("RAW_COMPLETE");
        assertThat(rdw.selectorOutcome()).isEqualTo("SELECTED_COMPLETE");
        assertThat(rdw.evidenceAdequacy()).isEqualTo("INADEQUATE_SOURCE_SUPPORT");
    }

    private static MayoKnowledgeSearchResult hit(String testId, String testName, String section, String text) {
        return new MayoKnowledgeSearchResult("internal-not-reported", "MAYO", MayoSourceDocument.INTERPRETIVE,
                "synthetic", testId, testName, section, 1, 1, 1, null, "CBC", text, "hash", 0.42);
    }
}
