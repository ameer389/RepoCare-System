package com.repocare.backend.ai.retrieval;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.repocare.backend.ai.context.PersonalContextRetrievalService;
import com.repocare.backend.ai.context.RetrievedPersonalContext;
import com.repocare.backend.ai.embedding.EmbeddingProvider;
import com.repocare.backend.ai.embedding.EmbeddingResult;
import com.repocare.backend.ai.knowledge.mayo.MayoSourceDocument;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoKnowledgeSearchResult;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoVectorKnowledgeRepository;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;

class Phase9FocusedRegressionTests {

    private static final AuthenticatedFirebasePrincipal PRINCIPAL =
            new AuthenticatedFirebasePrincipal("owner", null, null, false);
    private static final double[] VECTOR = new double[1536];

    private final PersonalContextRetrievalService personal = mock(PersonalContextRetrievalService.class);
    private final EmbeddingProvider embedding = mock(EmbeddingProvider.class);
    private final MayoVectorKnowledgeRepository repository = mock(MayoVectorKnowledgeRepository.class);
    private final HybridRetrievalManager manager = new HybridRetrievalManager(personal, embedding, repository);
    private final MayoEvidenceSelector selector = new MayoEvidenceSelector();

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = '|', value = {
            "What is ALT?|MAYO_ONLY",
            "Do I need to fast before an ALT blood test?|MAYO_ONLY",
            "What specimen type is required for an ALT test?|MAYO_ONLY",
            "What does elevated creatinine indicate?|MAYO_ONLY",
            "What does elevated serum creatinine indicate?|MAYO_ONLY",
            "What are the reference values for serum creatinine?|MAYO_ONLY",
            "وش الهيموجلوبين؟|MAYO_ONLY",
            "What does RDW-CV mean?|MAYO_ONLY",
            "What does absolute neutrophil count mean?|MAYO_ONLY",
            "وش يعني ارتفاع ALT؟|MAYO_ONLY",
            "What is direct bilirubin?|MAYO_ONLY",
            "What does urine creatinine mean?|MAYO_ONLY",
            "What are LDL and HDL?|MAYO_ONLY",
            "وش الفرق بين السكر الصايم والعشوائي؟|MAYO_ONLY",
            "هل لازم أصوم قبل التحليل؟|MAYO_ONLY",
            "كم نسبة الهيموجلوبين عندي؟|PERSONAL_ONLY",
            "What are my latest ALT results?|PERSONAL_ONLY",
            "وش يعني ارتفاع ALT عندي؟|HYBRID",
            "Do I need to fast for a marathon?|NONE",
            "Explain my Java code|NONE"
    })
    void balancedRoutingAcrossPanelsAndLanguages(String question, RetrievalMode expected) {
        when(embedding.embed(anyString())).thenReturn(new EmbeddingResult("gemini-embedding-2", 1536, VECTOR));
        when(repository.findNearest(any(double[].class), anyInt())).thenReturn(List.of());
        when(personal.retrieveHealthSummary(PRINCIPAL)).thenReturn(RetrievedPersonalContext.available(
                "HEALTH_SUMMARY", "healthSummary", "Synthetic", "synthetic"));
        when(personal.retrieveLatestMedicalReport(PRINCIPAL)).thenReturn(RetrievedPersonalContext.available(
                "MEDICAL_REPORT", "latest", "Synthetic", "synthetic"));

        RetrievalResult result = manager.retrieve(new RetrievalRequest(PRINCIPAL, question, null, null));

        assertThat(result.mode()).isEqualTo(expected);
    }

    @Test
    void embeddingUsesOnlyBoundedGenericTopicWithoutPersonalValueUnitOrIdentifier() {
        when(personal.retrieveLatestMedicalReport(PRINCIPAL)).thenReturn(RetrievedPersonalContext.available(
                "MEDICAL_REPORT", "latest", "Synthetic", "synthetic"));
        when(embedding.embed(anyString())).thenReturn(new EmbeddingResult("gemini-embedding-2", 1536, VECTOR));
        when(repository.findNearest(any(double[].class), anyInt())).thenReturn(List.of());

        manager.retrieve(new RetrievalRequest(PRINCIPAL,
                "My ALT result is > 60 U/L in report patient-123; what does that mean?", null, null));

        ArgumentCaptor<String> query = ArgumentCaptor.forClass(String.class);
        verify(embedding).embed(query.capture());
        assertThat(query.getValue()).isEqualTo("task: question answering | query: alt definition")
                .doesNotContain("60", "U/L", "patient-123", "my");
        verify(repository).findNearest(VECTOR, 12);
    }

    @Test
    void altDefinitionEvidenceIsPreserved() {
        MayoKnowledgeSearchResult alt = hit("alt", "ALT", "ALT", "CLINICAL_INFORMATION",
                "Alanine aminotransferase (ALT) is an enzyme.");
        assertThat(select("What is ALT?", alt)).containsExactly(alt);
    }

    @Test
    void sampleHandlingDoesNotAnswerPatientFasting() {
        MayoKnowledgeSearchResult handling = hit("handling", "ALT", "ALT", "SPECIMEN_REQUIREMENTS",
                "Centrifuge the serum tube and separate serum into an aliquot for transport.");
        assertThat(select("Do I need to fast before an ALT blood test?", handling)).isEmpty();
    }

    @Test
    void directPatientPreparationCanAnswerFasting() {
        MayoKnowledgeSearchResult preparation = hit("prep", "ALT", "ALT", "PATIENT_PREPARATION",
                "Patient preparation: fasting is not required for this ALT test.");
        assertThat(select("Do I need to fast before an ALT blood test?", preparation))
                .containsExactly(preparation);
    }

    @Test
    void ghrelinPreparationMentioningGlucoseCannotAnswerFastingGlucose() {
        MayoKnowledgeSearchResult ghrelin = hit("fghtp", "FGHTP", "Ghrelin Total (Plasma)",
                "PATIENT_PREPARATION", "Fasting: 10 to 12 hours. Avoid medications that may influence glucose, "
                        + "insulin, growth hormone, or somatostatin levels.");
        assertThat(select("Do I need to fast for a fasting glucose test?", ghrelin)).isEmpty();
    }

    @Test
    void ghrelinPreparationCannotAnswerArabicFastingVersusRandomGlucose() {
        MayoKnowledgeSearchResult ghrelin = hit("fghtp", "FGHTP", "Ghrelin Total (Plasma)",
                "PATIENT_PREPARATION", "Fasting is required because glucose and insulin may influence this test.");
        assertThat(select("وش الفرق بين السكر الصايم والعشوائي؟", ghrelin)).isEmpty();
    }

    @Test
    void genuineGlucosePreparationRemainsEligible() {
        MayoKnowledgeSearchResult glucose = hit("glucose", "GLU", "Glucose, Serum", "PATIENT_PREPARATION",
                "For a fasting glucose measurement, the patient should fast before collection.");
        assertThat(select("Do I need to fast for a fasting glucose test?", glucose)).containsExactly(glucose);
    }

    @Test
    void specimenRequirementsOutrankGeneralTitleChunks() {
        MayoKnowledgeSearchResult general = hit("general", "ALT", "ALT", "GENERAL", "ALT test title.");
        MayoKnowledgeSearchResult specimen = hit("specimen", "ALT", "ALT", "SPECIMEN_REQUIREMENTS",
                "Serum is the required specimen for ALT testing.");
        assertThat(select("What specimen type is required for an ALT test?", general, specimen))
                .containsExactly(specimen);
    }

    @Test
    void ambiguousCreatinineInterpretationDoesNotAssumeSerumOrUrine() {
        MayoKnowledgeSearchResult urine = hit("urine", "CREAU", "Creatinine, Urine", "INTERPRETATION",
                "Urine creatinine interpretation.");
        MayoKnowledgeSearchResult serum = hit("serum", "CREA", "Creatinine, Serum", "INTERPRETATION",
                "Serum creatinine interpretation.");
        assertThat(select("What does elevated creatinine indicate?", urine, serum)).isEmpty();
    }

    @Test
    void serumCreatinineExcludesUrineOnlyAndClearanceEvidence() {
        MayoKnowledgeSearchResult urine = hit("urine", "CREAU", "Creatinine, Urine", "INTERPRETATION",
                "Urine creatinine interpretation.");
        MayoKnowledgeSearchResult clearance = hit("clear", "CRCL", "Creatinine Clearance", "INTERPRETATION",
                "Creatinine clearance uses urine and serum.");
        MayoKnowledgeSearchResult serum = hit("serum", "CREA", "Creatinine, Serum", "INTERPRETATION",
                "High serum creatinine may have several clinical explanations.");
        assertThat(select("What does high serum creatinine mean?", urine, clearance, serum))
                .containsExactly(serum);
    }

    @Test
    void serumCreatinineReferenceValuesBeatAndExcludeClearance() {
        MayoKnowledgeSearchResult clearance = hit("caru", "CARU", "Creatinine Clearance, Urine", "REFERENCE_VALUES",
                "Creatinine clearance reference values.");
        MayoKnowledgeSearchResult creatinePanel = hit("crdps", "CRDPS", "Creatine Disorders Panel, Serum",
                "REFERENCE_VALUES", "This panel may discuss serum creatinine during differential evaluation.");
        MayoKnowledgeSearchResult renalAlgorithm = hit("rfama", "RFAMA", "Renal Function Algorithm",
                "REFERENCE_VALUES", "The algorithm may refer to serum creatinine reference values.");
        MayoKnowledgeSearchResult serum = hit("serum", "CRTS1", "Creatinine, Serum", "REFERENCE_VALUES",
                "Serum creatinine reference range varies by the documented population.");
        assertThat(select("What are the reference values for serum creatinine?",
                clearance, creatinePanel, renalAlgorithm, serum))
                .containsExactly(serum);
    }

    @Test
    void directAndTotalBilirubinAreNotSilentlySubstituted() {
        MayoKnowledgeSearchResult total = hit("total", "TBIL", "Total Bilirubin", "CLINICAL_INFORMATION",
                "Total bilirubin measurement.");
        MayoKnowledgeSearchResult direct = hit("direct", "DBIL", "Direct Bilirubin", "CLINICAL_INFORMATION",
                "Direct bilirubin is the conjugated fraction.");
        assertThat(select("What is direct bilirubin?", total, direct)).containsExactly(direct);
    }

    @Test
    void absoluteNeutrophilCountDoesNotUsePercentageOnlyEvidence() {
        MayoKnowledgeSearchResult percent = hit("percent", "NEUTP", "Neutrophils, Percent", "CLINICAL_INFORMATION",
                "Neutrophils are reported as a percentage.");
        MayoKnowledgeSearchResult absolute = hit("absolute", "ANC", "Absolute Neutrophil Count",
                "CLINICAL_INFORMATION", "The absolute neutrophil count reports an absolute number.");
        assertThat(select("What does absolute neutrophil count mean?", percent, absolute))
                .containsExactly(absolute);
    }

    @Test
    void broadCbcCanSupportAbsoluteNeutrophilCountButNotPercentageOnlyText() {
        MayoKnowledgeSearchResult percentage = hit("cbc-percent", "CBC", "Complete Blood Count",
                "CLINICAL_INFORMATION", "Neutrophils may be shown as a percentage of white blood cells.");
        MayoKnowledgeSearchResult absolute = hit("cbc-absolute", "CBC", "Complete Blood Count",
                "CLINICAL_INFORMATION", "The absolute neutrophil count reports the number of neutrophils.");
        assertThat(select("What does absolute neutrophil count mean?", percentage, absolute))
                .containsExactly(absolute);
        assertThat(MedicalQuestionProfile.analyze("What does absolute neutrophil count mean?")
                .genericEmbeddingQuery()).startsWith("absolute neutrophil count");
    }

    @Test
    void rdwCvRequiresSupportingCbcContentAndDefinitionAppropriateSection() {
        MayoKnowledgeSearchResult generic = hit("cbc-generic", "CBC", "Complete Blood Count",
                "CLINICAL_INFORMATION", "A CBC reports several red and white blood cell measurements.");
        MayoKnowledgeSearchResult referenceOnly = hit("cbc-reference", "CBC", "Complete Blood Count",
                "REFERENCE_VALUES", "Red cell distribution width (RDW-CV): synthetic interval.");
        MayoKnowledgeSearchResult explanation = hit("cbc-rdw", "CBC", "Complete Blood Count",
                "CLINICAL_INFORMATION", "Red cell distribution width (RDW-CV) describes variation in red cell size.");
        assertThat(select("What does RDW-CV mean?", generic, referenceOnly, explanation))
                .containsExactly(explanation);
    }

    @Test
    void fastingAndRandomGlucoseAreNotSilentlySubstituted() {
        MayoKnowledgeSearchResult random = hit("random", "GLUR", "Random Glucose, Serum", "CLINICAL_INFORMATION",
                "Random glucose can be collected without a fasting interval.");
        MayoKnowledgeSearchResult fasting = hit("fasting", "GLUF", "Fasting Glucose, Plasma", "CLINICAL_INFORMATION",
                "Fasting glucose is a distinct measurement.");
        assertThat(select("What is fasting glucose?", random, fasting)).containsExactly(fasting);
    }

    @Test
    void ldlAndHdlRequireCoverageOfBothRequestedMeasurements() {
        MayoKnowledgeSearchResult ldl = hit("ldl", "LDL", "LDL Cholesterol", "CLINICAL_INFORMATION",
                "LDL is a cholesterol measurement.");
        MayoKnowledgeSearchResult hdl = hit("hdl", "HDL", "HDL Cholesterol", "CLINICAL_INFORMATION",
                "HDL is a cholesterol measurement.");
        MayoKnowledgeSearchResult triglycerides = hit("tg", "TG", "Triglycerides", "CLINICAL_INFORMATION",
                "Triglycerides are a different lipid measurement.");
        assertThat(select("What are LDL and HDL?", triglycerides, ldl, hdl)).containsExactly(ldl, hdl);
        assertThat(select("What are LDL and HDL?", triglycerides, ldl)).isEmpty();
    }

    @Test
    void missingMeasurementAndReferenceEvidenceFailsClosed() {
        MayoKnowledgeSearchResult unrelated = hit("hdl", "HDL", "HDL Cholesterol", "CLINICAL_INFORMATION",
                "HDL cholesterol clinical information.");
        assertThat(select("What are the reference values for ALT?", unrelated)).isEmpty();
    }

    private List<MayoKnowledgeSearchResult> select(String question, MayoKnowledgeSearchResult... results) {
        return selector.select(MedicalQuestionProfile.analyze(question), List.of(results));
    }

    private MayoKnowledgeSearchResult hit(String id, String testId, String testName, String section, String text) {
        return new MayoKnowledgeSearchResult(id, "MAYO", MayoSourceDocument.INTERPRETIVE, "synthetic-v1",
                testId, testName, section, 1, 1, 1, null, null, text, "hash-" + id, 0.5);
    }
}
