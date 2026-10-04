package com.repocare.backend.ai.retrieval;

import static org.assertj.core.api.Assertions.assertThat;

import com.repocare.backend.ai.knowledge.mayo.MayoSourceDocument;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoKnowledgeSearchResult;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class MayoR2DiagnosticSupportTests {

    @Test
    void diagnosticsExposeFghtpAsCrossTestContaminationWithoutWeakeningRejection() {
        var prepared = MayoR2DiagnosticSupport.prepare("Do I need to fast for a fasting glucose test?",
                Set.of("GLUCOSE_FASTING"), "PREPARATION", false);
        MayoKnowledgeSearchResult fghtp = hit("FGHTP", "Ghrelin Total (Plasma)", "PATIENT_PREPARATION",
                "Fasting is required because glucose and insulin may influence this test.");

        MayoR2DiagnosticSupport.SelectionDiagnostic diagnostic =
                MayoR2DiagnosticSupport.select(prepared, List.of(fghtp));

        assertThat(diagnostic.selected()).isEmpty();
        assertThat(diagnostic.decisions()).singleElement().satisfies(decision -> {
            assertThat(decision.accepted()).isFalse();
            assertThat(decision.rejectionReason()).isEqualTo("CROSS_TEST_CONTAMINATION");
        });
    }

    @Test
    void comparisonRetainsCompatibleOneSidedEvidenceWithoutFastingCoverage() {
        var prepared = MayoR2DiagnosticSupport.prepare(
                "What is the difference between fasting glucose and random glucose?",
                new java.util.LinkedHashSet<>(List.of("GLUCOSE_FASTING", "GLUCOSE_RANDOM")),
                "DEFINITION", true);
        MayoKnowledgeSearchResult random = hit("GLURA", "Glucose, Random, Serum", "CLINICAL_INFORMATION",
                "Random glucose is collected without fasting.");

        MayoR2DiagnosticSupport.SelectionDiagnostic diagnostic =
                MayoR2DiagnosticSupport.select(prepared, List.of(random));

        assertThat(diagnostic.selected()).containsExactly(random);
        assertThat(diagnostic.decisions()).singleElement().satisfies(decision -> {
            assertThat(decision.rejectionReason()).isEqualTo("ACCEPTED");
            assertThat(decision.matchedCanonicalIdentities()).containsExactly("GLUCOSE_RANDOM");
        });
    }

    private static MayoKnowledgeSearchResult hit(String testId, String testName, String section, String text) {
        return new MayoKnowledgeSearchResult("chunk", "MAYO", MayoSourceDocument.INTERPRETIVE, "synthetic",
                testId, testName, section, 1, 1, 1, null, null, text, "hash", 0.5);
    }
}
