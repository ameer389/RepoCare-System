package com.repocare.backend.ai.retrieval;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.repocare.backend.ai.context.PersonalContextRetrievalService;
import com.repocare.backend.ai.embedding.EmbeddingProvider;
import com.repocare.backend.ai.embedding.EmbeddingResult;
import com.repocare.backend.ai.knowledge.mayo.MayoSourceDocument;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoKnowledgeSearchResult;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoVectorKnowledgeRepository;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

class MayoExplanationSectionEligibilityTests {
    private final MayoEvidenceSelector selector = new MayoEvidenceSelector();

    @ParameterizedTest
    @ValueSource(strings = {"What is hemoglobin?", "What does my hemoglobin result mean?",
            "Explain hemoglobin.", "Why is hemoglobin measured?"})
    void hemoglobinExplanationsKeepMedicalEvidenceAndExcludeSpecimenRequirements(String question) {
        var operational = hemoglobin("operational", "SPECIMEN_REQUIREMENTS",
                "CPT code 85018. Collect in an EDTA tube and refrigerate the specimen.");
        var medical = hemoglobin("medical", "CLINICAL_INFORMATION",
                "Hemoglobin is an oxygen-carrying protein in red blood cells.");
        assertThat(selector.select(MedicalQuestionProfile.analyze(question), List.of(operational, medical)))
                .containsExactly(medical);
    }

    @ParameterizedTest
    @ValueSource(strings = {"SPECIMEN_REQUIREMENTS", "COLLECTION_INSTRUCTIONS", "TRANSPORT_TEMPERATURE",
            "SPECIMEN_STABILITY_INFORMATION", "CPT_CODE_INFORMATION", "Specimen Requirements"})
    void knownOperationalSectionsAreIneligibleBeforeTheOutputBudget(String section) {
        var profile = MedicalQuestionProfile.analyze("Explain hemoglobin");
        var operational = hemoglobin("operational", section, "Collection and handling information.");
        assertThat(selector.select(profile, List.of(operational))).isEmpty();
        assertThat(selector.diagnose(profile, List.of(operational))).singleElement().satisfies(decision -> {
            assertThat(decision.accepted()).isFalse();
            assertThat(decision.reason()).isEqualTo("SECTION_NOT_RELEVANT");
        });
    }

    @ParameterizedTest
    @EnumSource(value = MedicalQuestionProfile.Intent.class, names = {"DEFINITION", "INTERPRETATION", "GENERAL"})
    void validatedExplanationIntentsUseTheSameEligibilityGate(MedicalQuestionProfile.Intent intent) {
        var profile = MedicalQuestionProfile.fromValidated("Explain this test", Set.of("HGB"),
                intent, false, null, false);
        var operational = hemoglobin("operational", "SPECIMEN_REQUIREMENTS", "EDTA tube; refrigerate specimen.");
        var medical = hemoglobin("medical", "CLINICAL_INFORMATION", "Hemoglobin carries oxygen in red blood cells.");
        assertThat(selector.select(profile, List.of(operational, medical))).containsExactly(medical);
    }

    @ParameterizedTest
    @ValueSource(strings = {"CLINICAL_INFORMATION", "USEFUL_FOR", "INTERPRETATION", "GENERAL"})
    void incidentalSpecimenWordsDoNotInvalidateMedicalEvidence(String section) {
        var medical = hemoglobin("medical", section,
                "Hemoglobin is an oxygen-carrying protein in red blood cells. A blood specimen is used to measure it; "
                        + "collection and transport conditions can affect measurement, while interpretation needs clinical context.");
        assertThat(selector.select(MedicalQuestionProfile.analyze("Explain hemoglobin"), List.of(medical)))
                .singleElement().isSameAs(medical);
    }

    @ParameterizedTest
    @ValueSource(strings = {"What sample is required for a hemoglobin test?",
            "Which specimen collection tube is required for hemoglobin?"})
    void supportedSpecimenQuestionsRetainAppropriateEvidence(String question) {
        var profile = MedicalQuestionProfile.analyze(question);
        var specimen = hemoglobin("specimen", "SPECIMEN_REQUIREMENTS", "Collect blood in an EDTA collection tube.");
        assertThat(profile.intent()).isEqualTo(MedicalQuestionProfile.Intent.SPECIMEN);
        assertThat(selector.select(profile, List.of(specimen))).containsExactly(specimen);
    }

    @Test
    void existingPatientPreparationEligibilityIsPreserved() {
        var profile = MedicalQuestionProfile.analyze("How should I prepare for an ALT test?");
        var preparation = hit("preparation", "ALT", "Alanine Aminotransferase, Serum", "PATIENT_PREPARATION",
                "Patient preparation: fasting is not required.");
        assertThat(profile.intent()).isEqualTo(MedicalQuestionProfile.Intent.PREPARATION);
        assertThat(selector.select(profile, List.of(preparation))).containsExactly(preparation);
    }

    @Test
    void excludedSectionsCannotDisplaceFiveEligibleMedicalChunks() {
        var candidates = new ArrayList<MayoKnowledgeSearchResult>();
        for (String section : List.of("SPECIMEN_REQUIREMENTS", "COLLECTION_INSTRUCTIONS", "TRANSPORT_TEMPERATURE",
                "SPECIMEN_STABILITY_INFORMATION", "CPT_CODE_INFORMATION")) {
            candidates.add(hemoglobin(section, section, "Operational information for " + section));
        }
        var medical = IntStream.range(0, 5).mapToObj(i -> hemoglobin("medical-" + i, "CLINICAL_INFORMATION",
                "Hemoglobin medical explanation part " + i)).toList();
        candidates.addAll(medical);
        assertThat(selector.select(MedicalQuestionProfile.analyze("Explain hemoglobin"), candidates))
                .containsExactlyElementsOf(medical);
    }

    @Test
    void operationalEvidenceCannotPretendToCompleteAMedicalComparison() {
        var ldl = hit("ldl", "LDL", "LDL Cholesterol", "CLINICAL_INFORMATION", "LDL is a cholesterol measurement.");
        var hdlHandling = hit("hdl", "HDL", "HDL Cholesterol", "SPECIMEN_REQUIREMENTS", "Specimen: serum.");
        assertThat(selector.select(MedicalQuestionProfile.analyze("Explain LDL and HDL"), List.of(ldl, hdlHandling)))
                .isEmpty();
    }

    @Test
    void onlyOperationalEvidenceLeavesTheExistingMayoUnavailableOutcome() {
        var personal = mock(PersonalContextRetrievalService.class);
        var embedding = mock(EmbeddingProvider.class);
        var repository = mock(MayoVectorKnowledgeRepository.class);
        when(embedding.embed(anyString())).thenReturn(new EmbeddingResult("offline", 1536, new double[1536]));
        when(repository.findNearest(any(), eq(12))).thenReturn(List.of(
                hemoglobin("operational", "SPECIMEN_REQUIREMENTS", "EDTA tube; refrigerate specimen.")));
        var manager = new HybridRetrievalManager(personal, embedding, repository);
        var result = manager.retrieve(new RetrievalRequest(
                new AuthenticatedFirebasePrincipal("offline-user", null, null, false), "Explain hemoglobin", "GENERAL", null));
        assertThat(result.mode()).isEqualTo(RetrievalMode.MAYO_ONLY);
        assertThat(result.mayoKnowledge()).isEmpty();
        verify(embedding).embed(anyString());
        verify(repository).findNearest(any(), eq(12));
        verifyNoInteractions(personal);
        verifyNoMoreInteractions(embedding, repository);
    }

    @Test
    void specimenQuestionsStillRequireTheRegisteredCanonicalIdentityAndCompatibleSpecimen() {
        var profile = MedicalQuestionProfile.fromValidated("What sample is required for sodium?", Set.of("SODIUM"),
                MedicalQuestionProfile.Intent.SPECIMEN, false, null, false);
        var serum = hit("serum", "NAS", "Sodium, Serum", "SPECIMEN_REQUIREMENTS", "Specimen: serum.");
        var urine = hit("urine", "NAS", "Sodium, Urine", "SPECIMEN_REQUIREMENTS", "Specimen: urine.");
        var wrongTest = hit("wrong-test", "OTHER", "Sodium, Serum", "SPECIMEN_REQUIREMENTS", "Specimen: serum.");
        assertThat(selector.select(profile, List.of(urine, wrongTest, serum))).containsExactly(serum);
    }

    private static MayoKnowledgeSearchResult hemoglobin(String id, String section, String text) {
        return hit(id, "HGB", "Hemoglobin, Blood", section, text);
    }

    private static MayoKnowledgeSearchResult hit(String id, String testId, String testName, String section, String text) {
        MayoSourceDocument document = Set.of("CLINICAL_INFORMATION", "USEFUL_FOR", "INTERPRETATION", "GENERAL")
                .contains(section) ? MayoSourceDocument.INTERPRETIVE : MayoSourceDocument.STANDARD;
        return new MayoKnowledgeSearchResult(id, "MAYO", document, "synthetic-v1", testId, testName, section,
                1, 2, 3, null, null, text, "hash-" + id, 0.8);
    }
}
