package com.repocare.backend.ai.retrieval;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.repocare.backend.ai.context.PersonalContextRetrievalService;
import com.repocare.backend.ai.embedding.EmbeddingProvider;
import com.repocare.backend.ai.embedding.EmbeddingResult;
import com.repocare.backend.ai.knowledge.mayo.MayoSourceDocument;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoKnowledgeSearchResult;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoVectorKnowledgeRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

public class MayoGlucoseClosureTests {
    public static List<MayoKnowledgeSearchResult> source() {
        try (var input = MayoGlucoseClosureTests.class.getResourceAsStream("/ai/mayo-glucose-closure-source.json")) {
            var hits = new ArrayList<MayoKnowledgeSearchResult>();
            for (var row : new ObjectMapper().readTree(input)) {
                hits.add(hit(row.path("testId").asText(), row.path("testName").asText(),
                        row.path("section").asText(), row.path("text").asText()));
            }
            return List.copyOf(hits);
        } catch (Exception ex) { throw new AssertionError(ex); }
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "GLUR1|Glucose, Random, Urine", "GLBF|Glucose, Body Fluid",
        "GLSF|Glucose, Spinal Fluid", "OTHER|Glucose, Random, Saliva",
        "OTHER|Glucose, Random, Serum and Urine", "OTHER|Glucose, Random, CSF"
    })
    void randomIdentityRejectsIncompatibleSpecimensEvenWithBloodWordsInContent(String id, String name) {
        var candidate = hit(id, name, "CLINICAL_INFORMATION",
                "Random and fasting glucose in blood and serum are discussed alongside this specimen.");
        for (var identities : List.of(Set.of("GLUCOSE_RANDOM"), Set.of("GLUCOSE_FASTING", "GLUCOSE_RANDOM"))) {
            var profile = MedicalQuestionProfile.fromValidated("glucose", identities,
                    MedicalQuestionProfile.Intent.DEFINITION, false, null, identities.size() > 1);
            assertThat(new MayoEvidenceSelector().select(profile, List.of(candidate))).isEmpty();
            assertThat(new MayoEvidenceSelector().diagnose(profile, List.of(candidate)))
                    .allSatisfy(d -> { assertThat(d.accepted()).isFalse(); assertThat(d.matchedTopicIds()).isEmpty(); });
        }
    }

    @Test void unrelatedFastingAndIncidentalFastingNeverEstablishFastingIdentity() {
        var profile = MedicalQuestionProfile.analyze("What is fasting glucose?");
        var fghtp = hit("FGHTP", "Ghrelin Total, Plasma", "CLINICAL_INFORMATION", "Fasting glucose affects ghrelin.");
        var unrelated = hit("INTC1", "Fasting (8 Hours or more) (Non-Orderable)", "CLINICAL_INFORMATION", "Fasting glucose.");
        var candidates = new ArrayList<>(source());
        candidates.addAll(List.of(fghtp, unrelated));
        assertThat(new MayoEvidenceSelector().select(profile, candidates)).isEmpty();
    }

    @Test void exactLocalSourceReplayRetainsOnlyRandomSerumForBothProfilePaths() {
        for (var profile : List.of(MedicalQuestionProfile.analyze("What is the difference between fasting glucose and random glucose?"),
                MedicalQuestionProfile.fromValidated("comparison", Set.of("GLUCOSE_FASTING", "GLUCOSE_RANDOM"),
                        MedicalQuestionProfile.Intent.DEFINITION, false, null, true))) {
            var selector = new MayoEvidenceSelector();
            assertThat(selector.select(profile, source())).hasSize(profile.intent() == MedicalQuestionProfile.Intent.PREPARATION ? 1 : 3)
                    .allSatisfy(h -> assertThat(h.testId()).isEqualTo("GLURA"));
            assertThat(selector.diagnose(profile, source())).filteredOn(MayoEvidenceSelector.CandidateDiagnostic::accepted)
                    .allSatisfy(d -> assertThat(d.matchedTopicIds()).containsExactly("GLUCOSE_RANDOM"));
        }
    }

    @Test void productionManagerUsesFanOutThenTheSameSpecimenGate() {
        var embedding = mock(EmbeddingProvider.class);
        when(embedding.embed(anyString())).thenReturn(new EmbeddingResult("offline", 1536, new double[1536]));
        var repository = mock(MayoVectorKnowledgeRepository.class);
        when(repository.findNearest(any(), eq(12))).thenReturn(source());
        var personal = mock(PersonalContextRetrievalService.class);
        var manager = new HybridRetrievalManager(personal, embedding, repository);
        var result = manager.retrieve(new RetrievalRequest(new com.repocare.backend.security.AuthenticatedFirebasePrincipal("offline-user", null, null, false),
                "What is the difference between fasting glucose and random glucose?", "GENERAL", null));
        assertThat(result.mayoKnowledge()).hasSize(1).allSatisfy(h -> assertThat(h.testId()).isEqualTo("GLURA"));
        verify(embedding, times(2)).embed(anyString());
        verify(repository, times(2)).findNearest(any(), eq(12));
        verifyNoInteractions(personal);
    }

    private static MayoKnowledgeSearchResult hit(String id, String name, String section, String text) {
        return new MayoKnowledgeSearchResult("offline", "MAYO", MayoSourceDocument.INTERPRETIVE,
                "public-source-replay", id, name, section, 1, 1, 1, null, null, text, "offline", 0.8);
    }
}
