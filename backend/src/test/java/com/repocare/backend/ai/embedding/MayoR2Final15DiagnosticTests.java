package com.repocare.backend.ai.embedding;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.repocare.backend.ai.knowledge.mayo.MayoSourceDocument;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoKnowledgeSearchResult;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoVectorKnowledgeRepository;
import com.repocare.backend.ai.retrieval.MayoR2DiagnosticSupport;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

class MayoR2Final15DiagnosticTests {
    private static final MayoR2DiagnosticRunner.Mode MODE = MayoR2DiagnosticRunner.Mode.SELECTOR_FINAL_15;
    private static final List<String> CODES = List.of("HCT", "LYMPH_ABS", "MONO_ABS", "EOS_ABS", "BASO_ABS",
            "TOTAL_PROTEIN", "BUN", "URIC_ACID", "SODIUM", "POTASSIUM", "CHLORIDE", "BICARBONATE",
            "CALCIUM", "PHOSPHORUS", "NON_HDL_C");
    // Synthetic excerpts exercise audited semantics; no personal data or cloud fixture loading.
    private static final List<String> TEXT = List.of(
            "HEMATOCRIT\nAdults: 40-50%", "LYMPHOCYTES\nAdults: 0.95-3.07 x 10(9)/L",
            "MONOCYTES\nAdults: 0.2-0.8 x 10(9)/L", "EOSINOPHILS\nAdults: 0.1-0.5 x 10(9)/L",
            "BASOPHILS\nAdults: 0.0-0.1 x 10(9)/L", "Serum total protein includes albumin and globulins.",
            "Blood urea nitrogen (BUN) measures nitrogen from urea metabolism.",
            "Uric acid is a product of purine metabolism and is excreted in urine.",
            "Sodium is the primary extracellular cation.", "Potassium is the major intracellular cation.",
            "Chloride is the major extracellular anion.", "Serum bicarbonate reflects electrolyte balance.",
            "Total calcium includes bound and ionized fractions.", "Inorganic phosphate is the measured serum fraction.",
            "Non-HDL cholesterol is used in cardiovascular risk assessment.");
    private static final List<String> NEIGHBOR = List.of("HEMOGLOBIN\n12-16 g/dL",
            "LYMPHOCYTES\n20-40%\nMONOCYTES\n0.2-0.8 x 10(9)/L", "MONOCYTES\n2-8%",
            "EOSINOPHILS\n1-4%", "BASOPHILS\n0-1%", "Albumin is a serum protein.",
            "Urea is a metabolic product.", "Uric acid crystals are present in urine.", "Na is incidental.",
            "Vitamin K is important for clotting.", "Chloride salts are reagents.",
            "Calculated blood gas bicarbonate and pCO2 are reported.", "Ionized calcium is the free fraction.",
            "Alkaline phosphatase is an enzyme.", "HDL, LDL and VLDL cholesterol are risk markers.");

    static IntStream identities() { return IntStream.range(0, 15); }

    @Test void fixedBatchHasExactIdentitiesIntentsQueriesAndSeparateApproval() {
        assertThat(MayoR2DiagnosticRunner.mode(new String[]{"selector-final-15"})).isSameAs(MODE);
        MayoR2DiagnosticRunner.validateFinalCases();
        assertThat(MODE.cases()).hasSize(15);
        assertThat(MODE.cases().stream().flatMap(c -> c.expectedCanonicalIdentities().stream()).toList())
                .containsExactlyElementsOf(CODES).doesNotHaveDuplicates();
        assertThat(MODE.cases()).extracting(MayoR2DiagnosticRunner.DiagnosticCase::id).doesNotHaveDuplicates();
        assertThat(MODE.maximumCalls()).isEqualTo(15);
        assertThat(MODE.reportPath()).isEqualTo(Path.of("target/mayo-r2-diagnostic/selector-final-fifteen.json"))
                .isNotEqualTo(MayoR2DiagnosticRunner.Mode.BASELINE.reportPath())
                .isNotEqualTo(MayoR2DiagnosticRunner.Mode.SELECTOR_RETEST_3.reportPath());
        assertThat(MODE.approval()).isEqualTo("MAYO_R2_SELECTOR_FINAL_15_APPROVED");
        for (var env : List.of(Map.of("GEMINI_API_KEY", "synthetic"),
                Map.of("GEMINI_API_KEY", "synthetic", MODE.approval(), "true"),
                Map.of("GEMINI_API_KEY", "synthetic", "MAYO_R2_SELECTOR_RETEST_3_APPROVED", "MAYO_R2_SELECTOR_RETEST_3_APPROVED")))
            assertThatThrownBy(() -> MayoR2DiagnosticRunner.preflight(env, MODE)).hasMessageContaining("approval");
        MayoR2DiagnosticRunner.preflight(Map.of("GEMINI_API_KEY", "synthetic", MODE.approval(), MODE.approval()), MODE);
        assertThatThrownBy(() -> MayoR2DiagnosticRunner.preflight(Map.of("GEMINI_API_KEY", "synthetic",
                MODE.approval(), MODE.approval(), "FIRESTORE_EMULATOR_HOST", "localhost:1"), MODE))
                .hasMessageContaining("emulator");
        assertThat(MODE.cases().stream().map(c -> MayoR2DiagnosticSupport.prepare(c.question(),
                c.expectedCanonicalIdentities(), c.intent(), false).sanitizedEmbeddingQuery()).toList())
                .containsExactly("task: question answering | query: hct reference values",
                        "task: question answering | query: lymph abs reference values",
                        "task: question answering | query: mono abs reference values",
                        "task: question answering | query: eos abs reference values",
                        "task: question answering | query: baso abs reference values",
                        "task: question answering | query: total protein definition",
                        "task: question answering | query: bun definition",
                        "task: question answering | query: uric acid definition",
                        "task: question answering | query: sodium definition",
                        "task: question answering | query: potassium definition",
                        "task: question answering | query: chloride definition",
                        "task: question answering | query: bicarbonate definition",
                        "task: question answering | query: calcium definition",
                        "task: question answering | query: phosphorus definition",
                        "task: question answering | query: non-HDL cholesterol clinical interpretation");
    }

    @Test void mockedBatchUsesExactly15CallsAndProducesCompletePrivateReports() throws Exception {
        var provider = mock(EmbeddingProvider.class);
        when(provider.embed(any(String.class))).thenReturn(new EmbeddingResult("synthetic", 1536, new double[1536]));
        var repository = mock(MayoVectorKnowledgeRepository.class);
        AtomicInteger index = new AtomicInteger();
        when(repository.findNearest(any(double[].class), eq(12))).thenAnswer(inv -> {
            int i = index.getAndIncrement();
            return List.of(hit(i, TEXT.get(i)), hit(i, NEIGHBOR.get(i)));
        });
        var report = MayoR2DiagnosticRunner.run(provider, new MayoRetrievalEvaluator.SearchOnlyRepository(repository), MODE);
        verify(provider, times(15)).embed(any(String.class));
        verify(repository, times(15)).findNearest(any(double[].class), eq(12));
        verifyNoMoreInteractions(provider, repository);
        assertThat(report.actualGeminiEmbeddingCalls()).isEqualTo(15);
        assertThat(report.maximumExpectedGeminiEmbeddingCalls()).isEqualTo(15);
        assertThat(report.actualFirestoreSearches()).isEqualTo(15);
        assertThat(report.maximumExpectedFirestoreSearches()).isEqualTo(15);
        assertThat(report.collection()).isEqualTo("mayoKnowledgeChunks_r2");
        assertThat(report.anthropicConstructed()).isFalse();
        assertThat(report.finalAnswerGenerated()).isFalse();
        assertThat(report.cases()).hasSize(15);
        for (int i = 0; i < 15; i++) {
            var c = report.cases().get(i);
            assertThat(c.canonicalIdentity()).isEqualTo(CODES.get(i));
            assertThat(c.panel()).isEqualTo(i < 5 ? "CBC" : i == 5 ? "LFT" : i == 14 ? "LIPID_PROFILE" : "KFT");
            assertThat(c.supportedQuestionType()).isEqualTo(i < 5 ? "REFERENCE" : i == 14 ? "INTERPRETATION" : "DEFINITION");
            assertThat(c.sourceSupportStatus()).isEqualTo("SOURCE_SUPPORTED");
            assertThat(c.sourceSupportNote()).contains("MAYO_REMAINING_SELECTOR_GAPS_AUDIT.md", "INTERPRETIVE");
            assertThat(c.rawIdentityCoverage()).containsExactly(CODES.get(i));
            assertThat(c.selectedIdentityCoverage()).containsExactly(CODES.get(i));
            assertThat(c.finalEvidenceCount()).isEqualTo(1);
            assertThat(c.classification()).isEqualTo("SUCCESS");
            assertThat(c.retrievalOutcome()).isEqualTo("RAW_COMPLETE");
            assertThat(c.selectorOutcome()).isEqualTo("SELECTED_COMPLETE");
            assertThat(c.evidenceAdequacy()).isEqualTo("ADEQUATE");
            assertThat(c.rawTop12Candidates()).hasSize(2);
            assertThat(c.rawTop12Candidates().get(1).selectorAccepted()).isFalse();
            assertThat(c.rawTop12Candidates().get(1).selectorReason()).isEqualTo("BIOMARKER_MISMATCH");
            assertThat(c.rawTop12Candidates().get(1).auditEvidenceReason()).startsWith("AUDIT_").isNotEqualTo("AUDIT_BOUNDARY_MATCH");
        }
        String json = new ObjectMapper().writeValueAsString(report);
        assertThat(json).doesNotContain("private-internal-key", "private-hash", "chunkId", "sourceVersion",
                "documentId", "credentials", "embeddingVector", "\"values\":", "projects/", "documents/");
    }

    @ParameterizedTest @MethodSource("identities")
    void independentAuditRejectsWrongOwnershipSpecimenGenericAndNeighborEvidence(int i) {
        var c = MODE.cases().get(i);
        var good = hit(i, TEXT.get(i));
        var prepared = MayoR2DiagnosticSupport.prepare(c.question(), c.expectedCanonicalIdentities(), c.intent(), false);
        for (var bad : List.of(hit(i, NEIGHBOR.get(i)), hit(i, "Routine laboratory information."),
                copy(good, "OTHER", good.testName(), good.section(), good.sourceDocument()),
                copy(good, good.testId(), good.testName() + ", Urine", good.section(), good.sourceDocument()),
                copy(good, good.testId(), good.testName(), "PATIENT_PREPARATION", good.sourceDocument()),
                copy(good, good.testId(), good.testName(), good.section(), MayoSourceDocument.STANDARD))) {
            var result = MayoR2DiagnosticSupport.select(prepared, List.of(bad));
            assertThat(result.selected()).isEmpty();
            assertThat(result.decisions().get(0).matchedCanonicalIdentities()).isEmpty();
            assertThat(result.decisions().get(0).auditEvidenceReason()).startsWith("AUDIT_").isNotEqualTo("AUDIT_BOUNDARY_MATCH");
        }
    }

    @Test void acceptedIdentityMentionAloneCannotCreateFalseDefinitionSuccess() {
        var repository = mock(MayoVectorKnowledgeRepository.class);
        when(repository.findNearest(any(double[].class), eq(12))).thenReturn(List.of(hit(8, "Sodium")));
        var report = MayoR2DiagnosticRunner.run(text -> new EmbeddingResult("synthetic", 1536, new double[1536]), repository, MODE);
        var sodium = report.cases().get(8);
        assertThat(sodium.finalEvidenceCount()).isEqualTo(1); // Production acceptance is not the audit oracle.
        assertThat(sodium.sourceSupportStatus()).isEqualTo("SOURCE_SUPPORTED");
        assertThat(sodium.selectedIdentityCoverage()).isEmpty();
        assertThat(sodium.classification()).isEqualTo("SELECTED_BUT_INCOMPLETE");
        assertThat(sodium.selectorOutcome()).isEqualTo("SELECTED_OUTSIDE_AUDITED_BOUNDARY");
        assertThat(sodium.evidenceAdequacy()).isEqualTo("INADEQUATE_SELECTED_BOUNDARY");
    }

    @Test void noCandidatesNeverBecomesSelectorFailureAndLimitsStayBounded() {
        var repository = mock(MayoVectorKnowledgeRepository.class);
        when(repository.findNearest(any(double[].class), eq(12))).thenReturn(List.of());
        var report = MayoR2DiagnosticRunner.run(text -> new EmbeddingResult("synthetic", 1536, new double[1536]), repository, MODE);
        assertThat(report.cases()).allSatisfy(c -> {
            assertThat(c.classification()).isEqualTo("INDEXED_BUT_NOT_RETRIEVED");
            assertThat(c.selectorOutcome()).isEqualTo("NO_EVIDENCE_SELECTED");
            assertThat(c.evidenceAdequacy()).isEqualTo("INCOMPLETE");
        });
        when(repository.findNearest(any(double[].class), eq(12))).thenReturn(IntStream.range(0, 20)
                .mapToObj(i -> hit(8, TEXT.get(8) + " Excerpt " + i)).toList());
        var bounded = MayoR2DiagnosticRunner.run(text -> new EmbeddingResult("synthetic", 1536, new double[1536]), repository, MODE);
        assertThat(bounded.cases()).allSatisfy(c -> {
            assertThat(c.rawTop12Candidates()).hasSize(12);
            assertThat(c.selectedTop5Evidence().size()).isLessThanOrEqualTo(5);
        });
    }

    @Test void providerFailureStopsImmediatelyWithoutRetriesOrSearches() {
        var provider = mock(EmbeddingProvider.class);
        var repository = mock(MayoVectorKnowledgeRepository.class);
        when(provider.embed(any(String.class))).thenThrow(new IllegalStateException("synthetic failure"));
        assertThatThrownBy(() -> MayoR2DiagnosticRunner.run(provider, repository, MODE))
                .hasMessage("synthetic failure");
        verify(provider).embed(any(String.class));
        verifyNoMoreInteractions(provider);
        verifyNoInteractions(repository);
    }

    private static MayoKnowledgeSearchResult hit(int i, String text) {
        String[] ids = {"CBC", "CBC", "CBC", "CBC", "CBC", "TP", "BUN", "URIC", "NAS", "KS", "CL", "HCO3", "CA", "PHOS", "LPSC1"};
        String[] names = {"Protein, Total, Serum", "Blood Urea Nitrogen (BUN), Serum", "Uric Acid, Serum", "Sodium, Serum",
                "Potassium, Serum", "Chloride, Serum", "Bicarbonate, Serum", "Calcium, Total, Serum", "Phosphorus (Inorganic), Serum", "Lipid Panel, Serum"};
        return new MayoKnowledgeSearchResult("private-internal-key", "MAYO", MayoSourceDocument.INTERPRETIVE, "private-version",
                ids[i], i < 5 ? "Complete Blood Cell Count (CBC) with Differential, Blood" : names[i - 5],
                i < 5 ? "REFERENCE_VALUES" : i == 14 ? "INTERPRETATION" : "CLINICAL_INFORMATION",
                1, 1, 1, null, null, text, "private-hash", 0.75);
    }
    private static MayoKnowledgeSearchResult copy(MayoKnowledgeSearchResult h, String id, String name,
            String section, MayoSourceDocument source) {
        return new MayoKnowledgeSearchResult(h.chunkId(), h.source(), source, h.sourceVersion(), id, name,
                section, 1, 1, 1, h.biomarkerCode(), h.panel(), h.text(), h.contentHash(), h.vectorDistance());
    }
}
