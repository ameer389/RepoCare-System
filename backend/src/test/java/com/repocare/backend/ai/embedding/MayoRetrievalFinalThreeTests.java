package com.repocare.backend.ai.embedding;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoVectorKnowledgeRepository;
import com.repocare.backend.ai.retrieval.MayoClosureSourceTests;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class MayoRetrievalFinalThreeTests {
    private final MayoR2DiagnosticRunner.Mode mode = MayoR2DiagnosticRunner.Mode.RETRIEVAL_FINAL_3;
    @Test void exactThreeReusedCasesNeedSeparateApprovalAndFourCallBudget() {
        assertThat(MayoR2DiagnosticRunner.mode(new String[]{"retrieval-final-3"})).isSameAs(mode);
        assertThat(mode.cases()).extracting(MayoR2DiagnosticRunner.DiagnosticCase::id)
                .containsExactly("SODIUM_DEFINITION", "NON_HDL_C_INTERPRETATION", "FASTING_VS_RANDOM_GLUCOSE");
        assertThat(mode.cases().get(0)).isSameAs(MayoR2DiagnosticRunner.FINAL_CASES.get(8));
        assertThat(mode.cases().get(1)).isSameAs(MayoR2DiagnosticRunner.FINAL_CASES.get(14));
        assertThat(mode.cases().get(2)).isSameAs(MayoR2DiagnosticRunner.CASES.get(5));
        assertThat(mode.maximumCalls()).isEqualTo(4);
        assertThat(mode.reportPath().toString().replace('\\', '/')).isEqualTo("target/mayo-r2-diagnostic/retrieval-final-three.json");
        assertThat(mode.approval()).isEqualTo("MAYO_R2_RETRIEVAL_FINAL_3_APPROVED");
        for (var env : List.of(Map.of("GEMINI_API_KEY", "offline"), Map.of("GEMINI_API_KEY", "offline",
                mode.approval(), "true"), Map.of("GEMINI_API_KEY", "offline", "MAYO_R2_SELECTOR_FINAL_15_APPROVED",
                        "MAYO_R2_SELECTOR_FINAL_15_APPROVED")))
            assertThatThrownBy(() -> MayoR2DiagnosticRunner.preflight(env, mode)).hasMessageContaining("approval");
        MayoR2DiagnosticRunner.preflight(Map.of("GEMINI_API_KEY", "offline", mode.approval(), mode.approval()), mode);
    }

    @Test void sourceReplayFixesSodiumAndNonHdlWithoutInventingFastingSupport() throws Exception {
        var embedding = mock(EmbeddingProvider.class);
        when(embedding.embed(anyString())).thenReturn(new EmbeddingResult("offline", 1536, new double[1536]));
        var repository = mock(MayoVectorKnowledgeRepository.class);
        when(repository.findNearest(any(), eq(12))).thenReturn(MayoClosureSourceTests.source("NAS"),
                MayoClosureSourceTests.source("LPSC1"), MayoClosureSourceTests.source("GLURA"), MayoClosureSourceTests.source("GLURA"));
        var report = MayoR2DiagnosticRunner.run(embedding, repository, mode);
        assertThat(report.actualGeminiEmbeddingCalls()).isEqualTo(4);
        assertThat(report.actualFirestoreSearches()).isEqualTo(4);
        var query = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(embedding, times(4)).embed(query.capture());
        assertThat(query.getAllValues()).containsExactly("task: question answering | query: sodium definition",
                "task: question answering | query: non-HDL cholesterol clinical interpretation",
                "task: question answering | query: fasting glucose definition",
                "task: question answering | query: random glucose definition");
        verify(repository, times(4)).findNearest(any(), eq(12));
        verifyNoMoreInteractions(embedding, repository);
        assertThat(report.cases().subList(0, 2)).allSatisfy(c -> {
            assertThat(c.classification()).isEqualTo("SUCCESS");
            assertThat(c.finalEvidenceCount()).isEqualTo(2);
            assertThat(c.evidenceAdequacy()).isEqualTo("ADEQUATE");
        });
        assertThat(report.cases().get(0).selectedTop5Evidence()).extracting(MayoR2DiagnosticRunner.CandidateRow::auditEvidenceReason)
                .containsExactly("AUDIT_BOUNDARY_MATCH", "AUDIT_SUPPORTING_CONTEXT");
        var glucose = report.cases().get(2);
        assertThat(glucose.sourceSupportStatus()).isEqualTo("SOURCE_PARTIAL");
        assertThat(glucose.classification()).isEqualTo("SOURCE_PARTIAL");
        assertThat(glucose.rawIdentityCoverage()).containsExactly("GLUCOSE_RANDOM");
        assertThat(glucose.selectedIdentityCoverage()).containsExactly("GLUCOSE_RANDOM");
        assertThat(glucose.rawMergedCandidates()).hasSize(2);
        assertThat(glucose.sanitizedEmbeddingQueries()).hasSize(2);
        assertThat(glucose.multiMeasurementStatus()).isEqualTo("MULTI_PARTIAL");
        assertThat(glucose.evidenceAdequacy()).isEqualTo("PARTIAL_SOURCE_SUPPORT");
        assertThat(new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(report))
                .doesNotContain("chunkId", "contentHash", "offline-corrected-manifest", "credentials", "\"values\":");
    }

    @Test void searchBudgetBlocksBeforeDelegateAndNeverAllowsWrites() {
        var repository = mock(MayoVectorKnowledgeRepository.class);
        var guard = new MayoR2DiagnosticRunner.CountingSearch(repository, 4);
        for (int i = 0; i < 4; i++) guard.findNearest(new double[1536], 12);
        assertThatThrownBy(() -> guard.findNearest(new double[1536], 12)).hasMessageContaining("budget");
        assertThatThrownBy(() -> guard.upsert(null)).hasMessage("SEARCH_ONLY");
        assertThatThrownBy(() -> guard.findByChunkId("internal")).hasMessage("SEARCH_ONLY");
        assertThatThrownBy(guard::listStoredChunkIdentities).hasMessage("SEARCH_ONLY");
        verify(repository, times(4)).findNearest(any(), eq(12));
        verifyNoMoreInteractions(repository);
    }

    @Test void supportingInterpretationAloneNeverProvesADefinition() {
        var repository = mock(MayoVectorKnowledgeRepository.class);
        when(repository.findNearest(any(), eq(12))).thenReturn(List.of(MayoClosureSourceTests.source("NAS").get(1)));
        var report = MayoR2DiagnosticRunner.run(text -> new EmbeddingResult("offline", 1536, new double[1536]), repository, mode);
        var sodium = report.cases().get(0);
        assertThat(sodium.finalEvidenceCount()).isEqualTo(1);
        assertThat(sodium.selectedIdentityCoverage()).isEmpty();
        assertThat(sodium.evidenceAdequacy()).isNotEqualTo("ADEQUATE");
        assertThat(sodium.classification()).isNotEqualTo("SUCCESS");
    }
}
