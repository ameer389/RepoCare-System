package com.repocare.backend.ai.embedding;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoVectorKnowledgeRepository;
import com.repocare.backend.ai.retrieval.MayoGlucoseClosureTests;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class MayoGlucoseFinalClosureTests {
    private final MayoR2DiagnosticRunner.Mode mode = MayoR2DiagnosticRunner.Mode.GLUCOSE_FINAL_CLOSURE;

    @Test void onlyGlucoseWithSeparateApprovalAndTwoCallBudget() {
        assertThat(MayoR2DiagnosticRunner.mode(new String[]{"glucose-final-closure"})).isSameAs(mode);
        assertThat(mode.cases()).extracting(MayoR2DiagnosticRunner.DiagnosticCase::id)
                .containsExactly("FASTING_VS_RANDOM_GLUCOSE");
        assertThat(mode.maximumCalls()).isEqualTo(2);
        assertThat(mode.reportPath().toString().replace('\\', '/')).isEqualTo("target/mayo-r2-diagnostic/glucose-final-closure.json");
        assertThat(mode.preservesReport()).isTrue();
        assertThat(mode.approval()).isEqualTo("MAYO_R2_GLUCOSE_FINAL_CLOSURE_APPROVED");
        for (var env : List.of(Map.of("GEMINI_API_KEY", "offline"), Map.of("GEMINI_API_KEY", "offline", mode.approval(), "true")))
            assertThatThrownBy(() -> MayoR2DiagnosticRunner.preflight(env, mode)).hasMessageContaining("approval");
        MayoR2DiagnosticRunner.preflight(Map.of("GEMINI_API_KEY", "offline", mode.approval(), mode.approval()), mode);
        assertThatThrownBy(() -> MayoR2DiagnosticRunner.preflight(Map.of("GEMINI_API_KEY", "offline",
                mode.approval(), mode.approval(), "FIRESTORE_EMULATOR_HOST", "localhost"), mode)).hasMessageContaining("emulator");
    }

    @Test void sourceReplayCannotCompleteComparisonFromUnrelatedSpecimens() {
        var embedding = mock(EmbeddingProvider.class);
        when(embedding.embed(anyString())).thenReturn(new EmbeddingResult("offline", 1536, new double[1536]));
        var repository = mock(MayoVectorKnowledgeRepository.class);
        when(repository.findNearest(any(), eq(12))).thenReturn(MayoGlucoseClosureTests.source());
        var report = MayoR2DiagnosticRunner.run(embedding, repository, mode);
        assertThat(report.collection()).isEqualTo("mayoKnowledgeChunks_r2");
        assertThat(report.actualGeminiEmbeddingCalls()).isEqualTo(2);
        assertThat(report.actualFirestoreSearches()).isEqualTo(2);
        assertThat(report.anthropicConstructed()).isFalse();
        assertThat(report.finalAnswerGenerated()).isFalse();
        var c = report.cases().get(0);
        assertThat(c.sanitizedEmbeddingQueries()).containsExactly("task: question answering | query: fasting glucose definition",
                "task: question answering | query: random glucose definition");
        assertThat(c.classification()).isEqualTo("SOURCE_PARTIAL");
        assertThat(c.multiMeasurementStatus()).isEqualTo("MULTI_PARTIAL");
        assertThat(c.retrievalOutcome()).isEqualTo("RAW_PARTIAL");
        assertThat(c.selectorOutcome()).isEqualTo("SELECTED_PARTIAL");
        assertThat(c.evidenceAdequacy()).isEqualTo("PARTIAL_SOURCE_SUPPORT");
        assertThat(c.selectedIdentityCoverage()).containsExactly("GLUCOSE_RANDOM");
        assertThat(c.selectedTop5Evidence()).hasSize(3).allSatisfy(h -> assertThat(h.testId()).isEqualTo("GLURA"));
        assertThat(c.rawMergedCandidates()).filteredOn(h -> !h.testId().equals("GLURA"))
                .allSatisfy(h -> { assertThat(h.selectorAccepted()).isFalse(); assertThat(h.matchedCanonicalIdentities()).isEmpty(); });
        verify(embedding, times(2)).embed(anyString());
        verify(repository, times(2)).findNearest(any(), eq(12));
        verifyNoMoreInteractions(embedding, repository);
    }

    @Test void bothBudgetsStopBeforeThirdDelegateCallAndWritesRemainBlocked() {
        var embedding = mock(EmbeddingProvider.class);
        var embeddingGuard = new MayoR2DiagnosticRunner.CountingEmbedding(embedding, 2);
        embeddingGuard.embed("one"); embeddingGuard.embed("two");
        assertThatThrownBy(() -> embeddingGuard.embed("three")).hasMessageContaining("budget");
        verify(embedding, times(2)).embed(anyString());
        var repository = mock(MayoVectorKnowledgeRepository.class);
        var searchGuard = new MayoR2DiagnosticRunner.CountingSearch(repository, 2);
        searchGuard.findNearest(new double[1536], 12); searchGuard.findNearest(new double[1536], 12);
        assertThatThrownBy(() -> searchGuard.findNearest(new double[1536], 12)).hasMessageContaining("budget");
        assertThatThrownBy(() -> searchGuard.upsert(null)).hasMessage("SEARCH_ONLY");
        verify(repository, times(2)).findNearest(any(), eq(12));
        verifyNoMoreInteractions(embedding, repository);
    }
}
