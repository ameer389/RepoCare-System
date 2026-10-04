package com.repocare.backend.ai.retrieval;

import static org.assertj.core.api.Assertions.assertThat;

import com.repocare.backend.ai.knowledge.mayo.MayoSourceDocument;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoKnowledgeSearchResult;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class MayoEvidenceSelectorRootCauseTests {

    @Test
    void observedMcvCbcCandidateIsAcceptedByValidatedIdentityAndExplicitContent() {
        var result = select("What does MCV mean?", Set.of("MCV"), hit("CBC",
                "Complete Blood Cell Count (CBC) with Differential, Blood", "CLINICAL_INFORMATION",
                "The mean corpuscular volume (MCV) is the average volume of red blood cells."));

        assertThat(result.selected()).hasSize(1);
        assertThat(result.decisions()).singleElement().satisfies(decision -> {
            assertThat(decision.matchedCanonicalIdentities()).containsExactly("MCV");
            assertThat(decision.rejectionReason()).isEqualTo("ACCEPTED");
        });
    }

    @Test
    void observedDedicatedGgtCandidateIsAcceptedByValidatedIdentityAndMetadata() {
        var result = select("What does GGT mean?", Set.of("GGT"), hit("GGT",
                "Gamma-Glutamyltransferase (GGT), Serum", "CLINICAL_INFORMATION",
                "Gamma-glutamyltransferase is an enzyme found primarily in the liver."));

        assertThat(result.selected()).hasSize(1);
        assertThat(result.decisions()).singleElement().satisfies(decision -> {
            assertThat(decision.matchedCanonicalIdentities()).containsExactly("GGT");
            assertThat(decision.rejectionReason()).isEqualTo("ACCEPTED");
        });
    }

    @Test
    void genericRdwCbcTextIsNotPromotedToRdwCv() {
        var result = select("What does RDW-CV mean?", Set.of("RDW_CV"), hit("CBC",
                "Complete Blood Cell Count (CBC) with Differential, Blood", "CLINICAL_INFORMATION",
                "Red cell distribution width (RDW) describes variation in red blood cell size."));

        assertThat(result.selected()).isEmpty();
    }

    @Test
    void safetyControlsRejectGhrelinAndWrongTest() {
        var fasting = MayoR2DiagnosticSupport.prepare("Do I need to fast for a fasting glucose test?",
                Set.of("GLUCOSE_FASTING"), "PREPARATION", false);
        var ghrelin = hit("FGHTP", "Ghrelin Total (Plasma)", "PATIENT_PREPARATION",
                "Fasting is required because glucose and insulin may influence this test.");
        assertThat(MayoR2DiagnosticSupport.select(fasting, List.of(ghrelin)).selected()).isEmpty();

        var ggt = select("What does GGT mean?", Set.of("GGT"), hit("ALP",
                "Alkaline Phosphatase, Serum", "CLINICAL_INFORMATION",
                "Alkaline phosphatase is an enzyme measured in liver evaluation."));
        assertThat(ggt.selected()).isEmpty();
    }

    @Test
    void cbcIdentityDistinctionsRemainExplicit() {
        var mcv = MayoR2DiagnosticSupport.prepare("What does MCV mean?", Set.of("MCV"), "DEFINITION", false);
        assertThat(MayoR2DiagnosticSupport.select(mcv, List.of(hit("CBC", "Complete Blood Count",
                "CLINICAL_INFORMATION", "Mean corpuscular hemoglobin (MCH) is a red-cell index."))).selected())
                .isEmpty();

        var rdwCv = MayoR2DiagnosticSupport.prepare("What does RDW-CV mean?",
                Set.of("RDW_CV"), "DEFINITION", false);
        assertThat(MayoR2DiagnosticSupport.select(rdwCv, List.of(hit("CBC", "Complete Blood Count",
                "CLINICAL_INFORMATION", "RDW-SD describes the standard deviation of red-cell volumes."))).selected())
                .isEmpty();
    }

    private static MayoR2DiagnosticSupport.SelectionDiagnostic select(String question, Set<String> identities,
            MayoKnowledgeSearchResult candidate) {
        var prepared = MayoR2DiagnosticSupport.prepare(question, identities, "DEFINITION", false);
        return MayoR2DiagnosticSupport.select(prepared, List.of(candidate));
    }

    private static MayoKnowledgeSearchResult hit(String testId, String testName, String section, String text) {
        return new MayoKnowledgeSearchResult("chunk", "MAYO", MayoSourceDocument.INTERPRETIVE, "synthetic",
                testId, testName, section, 1, 1, 1, null, null, text, "hash", 0.73);
    }
}
