package com.repocare.backend.ai.retrieval;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
import com.repocare.backend.ai.embedding.*;
import com.repocare.backend.ai.knowledge.mayo.MayoSourceDocument;
import com.repocare.backend.ai.knowledge.mayo.persistence.*;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class MayoRetrievalPlannerTests {
    private final QueryEmbeddingInputFormatter formatter = new QueryEmbeddingInputFormatter();
    private final EmbeddingProvider embedding = mock(EmbeddingProvider.class);
    private final MayoVectorKnowledgeRepository repository = mock(MayoVectorKnowledgeRepository.class);
    private MedicalQuestionProfile profile(Set<String> codes) {
        return MedicalQuestionProfile.fromValidated("Patient-private-id 123", codes,
                MedicalQuestionProfile.Intent.DEFINITION, false, null, codes.size() > 1);
    }
    private void vectors() { when(embedding.embed(anyString())).thenReturn(new EmbeddingResult("offline", 1536, new double[1536])); }

    @Test void safePhrasesPreserveCanonicalIdentityAndContainNoQuestionOrValues() {
        var p = profile(Set.of("NON_HDL_C"));
        assertThat(MayoRetrievalPlanner.queries(p, formatter)).containsExactly(
                "task: question answering | query: non-HDL cholesterol definition");
        assertThat(p.topicIds()).containsExactly("NON_HDL_C");
        assertThat(MayoRetrievalPlanner.queries(profile(Set.of("GLUCOSE_RANDOM", "GLUCOSE_FASTING")), formatter))
                .containsExactly("task: question answering | query: fasting glucose definition",
                        "task: question answering | query: random glucose definition");
    }

    @Test void twoSupportedIdentitiesUseTwoQueriesAndOriginalCompleteSelectorProfile() {
        vectors();
        var a = hit("ALT", "Alanine Aminotransferase, Serum", "ALT is an enzyme.", 0.7);
        var b = hit("AST", "Aspartate Aminotransferase, Serum", "AST is an enzyme.", 0.6);
        when(repository.findNearest(any(), eq(12))).thenReturn(List.of(a), List.of(b, a));
        var p = profile(Set.of("AST", "ALT"));
        var result = MayoRetrievalPlanner.retrieve(p, formatter, embedding, repository);
        assertThat(result.candidates()).containsExactly(a, b);
        assertThat(new MayoEvidenceSelector().select(p, result.candidates())).containsExactly(a, b);
        verify(embedding).embed("task: question answering | query: alt definition");
        verify(embedding).embed("task: question answering | query: ast definition");
        verify(repository, times(2)).findNearest(any(), eq(12));
        verifyNoMoreInteractions(embedding, repository);
    }

    @Test void duplicatesRetainBestSimilarityWithoutConflatingSourceDocuments() {
        var first = hit("ALT", "ALT, Serum", "ALT is an enzyme.", 0.6);
        var better = hit("ALT", "ALT, Serum", "ALT is an enzyme.", 0.8);
        var standard = new MayoKnowledgeSearchResult("other", first.source(), MayoSourceDocument.STANDARD,
                first.sourceVersion(), first.testId(), first.testName(), first.section(), 1, 1, 1, null, null,
                first.text(), "hash", 0.9);
        var merged = MayoRetrievalPlanner.merge(List.of(new MayoRetrievalPlanner.QueryCandidates("one", List.of(first)),
                new MayoRetrievalPlanner.QueryCandidates("two", List.of(better, standard))));
        assertThat(merged).containsExactly(better, standard);
    }

    @Test void partialSourceDoesNotBecomeCompleteAndFghtpDoesNotSatisfyFasting() {
        vectors();
        var fghtp = hit("FGHTP", "Ghrelin Total, Plasma", "Fasting glucose affects this test.", 0.99);
        when(repository.findNearest(any(), eq(12))).thenReturn(List.of(fghtp), MayoClosureSourceTests.source("GLURA"));
        var p = profile(Set.of("GLUCOSE_FASTING", "GLUCOSE_RANDOM"));
        var result = MayoRetrievalPlanner.retrieve(p, formatter, embedding, repository);
        assertThat(new MayoEvidenceSelector().select(p, result.candidates()))
                .containsExactlyElementsOf(MayoClosureSourceTests.source("GLURA"));
        assertThat(new MayoEvidenceSelector().diagnose(p, result.candidates()))
                .filteredOn(MayoEvidenceSelector.CandidateDiagnostic::accepted)
                .allSatisfy(d -> assertThat(d.matchedTopicIds()).containsExactly("GLUCOSE_RANDOM"));
        assertThat(new MayoEvidenceSelector().select(profile(Set.of("GLUCOSE_RANDOM")), MayoClosureSourceTests.source("GLURA")))
                .isNotEmpty();
    }

    @Test void unsupportedSecondIdentityDoesNotLeakPartialEvidenceAsComplete() {
        vectors();
        var a = hit("ALT", "ALT, Serum", "ALT is an enzyme.", 0.7);
        when(repository.findNearest(any(), eq(12))).thenReturn(List.of(a));
        var p = profile(Set.of("ALT", "RDW_SD"));
        var result = MayoRetrievalPlanner.retrieve(p, formatter, embedding, repository);
        assertThat(new MayoEvidenceSelector().select(p, result.candidates())).isEmpty();
    }

    @Test void budgetRejectsBeforeAnyNetworkAndCandidateCountIsBounded() {
        assertThatThrownBy(() -> MayoRetrievalPlanner.retrieve(profile(Set.of("ALT", "AST", "SODIUM", "GGT", "MCV")),
                formatter, embedding, repository)).hasMessageContaining("budget");
        verifyNoInteractions(embedding, repository);
        vectors();
        when(repository.findNearest(any(), eq(12))).thenAnswer(call -> IntStream.range(0, 30)
                .mapToObj(i -> hit("ALT", "ALT", "ALT " + i, 0.5)).toList());
        var result = MayoRetrievalPlanner.retrieve(profile(Set.of("ALT", "AST", "GGT", "MCV")), formatter, embedding, repository);
        assertThat(result.queries()).hasSize(4).allSatisfy(q -> assertThat(q.candidates()).hasSize(12));
        assertThat(result.candidates().size()).isLessThanOrEqualTo(48);
        verify(embedding, times(4)).embed(anyString());
        verify(repository, times(4)).findNearest(any(), eq(12));
    }

    @Test void singleIdentityUsesExactlyOneQuery() {
        vectors();
        when(repository.findNearest(any(), eq(12))).thenReturn(List.of());
        MayoRetrievalPlanner.retrieve(profile(Set.of("SODIUM")), formatter, embedding, repository);
        verify(embedding).embed("task: question answering | query: sodium definition");
        verify(repository).findNearest(any(), eq(12));
        verifyNoMoreInteractions(embedding, repository);
    }

    static MayoKnowledgeSearchResult hit(String id, String name, String text, double score) {
        return new MayoKnowledgeSearchResult("offline", "MAYO", MayoSourceDocument.INTERPRETIVE, "offline",
                id, name, "CLINICAL_INFORMATION", 1, 1, 1, null, null, text, "hash", score);
    }
}
