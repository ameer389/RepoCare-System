package com.repocare.backend.ai.knowledge.mayo;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class MayoStructureDetectionTests {

    private final MayoTestBoundaryDetector testBoundaryDetector = new MayoTestBoundaryDetector();
    private final MayoSectionDetector sectionDetector = new MayoSectionDetector();

    @Test
    void detectsRealStandardTestStartsAndPreservesMayoCodeAsTestId() {
        List<MayoTestBlock> tests = testBoundaryDetector.detectTests(List.of(new MayoPage(
                1,
                """
                DHVD 1,25-Dihydroxyvitamin D, Serum
                8822
                Specimen Requirements:
                Patient Preparation: Fasting preferred.
                1433E 14-3-3 eta, Serum
                624066
                Specimen Requirements:
                Collection Instructions:
                Centrifuge specimen.
                """)),
                MayoSourceDocument.STANDARD);

        assertThat(tests).hasSize(2);
        assertThat(tests).extracting(MayoTestBlock::testName)
                .containsExactly("1,25-Dihydroxyvitamin D, Serum", "14-3-3 eta, Serum");
        assertThat(tests).extracting(MayoTestBlock::testId).containsExactly("DHVD", "1433E");
        assertThat(tests.get(0).lines()).extracting(MayoTextLine::text).contains("8822");
    }

    @Test
    void detectsRealInterpretiveTestStartsAcrossPages() {
        List<MayoTestBlock> tests = testBoundaryDetector.detectTests(List.of(
                new MayoPage(
                        2,
                        """
                        HCMGG Hypertrophic Cardiomyopathy Gene Panel, Varies
                        617281
                        Clinical Information:
                        First test content.
                        """),
                new MayoPage(
                        3,
                        """
                        HIESG Hyper-IgE Syndrome Gene Panel, Varies
                        619816
                        Reference Values:
                        An interpretive report will be provided.
                        """)),
                MayoSourceDocument.INTERPRETIVE);

        assertThat(tests).hasSize(2);
        assertThat(tests).extracting(MayoTestBlock::testId).containsExactly("HCMGG", "HIESG");
        assertThat(tests).extracting(MayoTestBlock::testName)
                .containsExactly(
                        "Hypertrophic Cardiomyopathy Gene Panel, Varies",
                        "Hyper-IgE Syndrome Gene Panel, Varies");
    }

    @Test
    void rejectsKnownStructuralLabelsAsFalseTestStarts() {
        List<MayoTestBlock> tests = testBoundaryDetector.detectTests(List.of(new MayoPage(
                1,
                """
                DHVD 1,25-Dihydroxyvitamin D, Serum
                8822
                Specimen Requirements:
                CPT Code Information:
                82652
                HCMGG Hypertrophic Cardiomyopathy Gene Panel, Varies
                617281
                Specimen Requirements:
                """)),
                MayoSourceDocument.STANDARD);

        assertThat(tests).hasSize(2);
        assertThat(tests).extracting(MayoTestBlock::testId).containsExactly("DHVD", "HCMGG");
        assertThat(tests).extracting(MayoTestBlock::testName)
                .doesNotContain("Code Information:");
    }

    @Test
    void recognizedInterpretiveSectionHeadingsCreateSectionsAndGeneralContentIsRetained() {
        MayoTestBlock test = testBoundaryDetector.detectTests(List.of(new MayoPage(
                3,
                """
                DHVD 1,25-Dihydroxyvitamin D, Serum
                8822
                Catalog line before the first section.
                Useful For:
                Kidney function evaluation.
                Reference Values:
                0.74-1.35 mg/dL
                Clinical References:
                Reference citation.
                """)),
                MayoSourceDocument.INTERPRETIVE).get(0);

        MayoTestBlock sectioned = sectionDetector.detectSections(List.of(test), MayoSourceDocument.INTERPRETIVE).get(0);

        assertThat(sectioned.sections()).extracting(MayoSection::section)
                .containsExactly("GENERAL", "USEFUL_FOR", "REFERENCE_VALUES", "CLINICAL_REFERENCES");
        assertThat(sectioned.sections().get(0).text()).contains("Catalog line before the first section.");
        assertThat(sectioned.sections().get(1).text()).contains("Kidney function evaluation.");
        assertThat(sectioned.sections().get(2).text()).contains("0.74-1.35 mg/dL");
    }

    @Test
    void standardSectionDetectionSupportsSameLineHeadingContent() {
        MayoTestBlock test = testBoundaryDetector.detectTests(List.of(new MayoPage(
                5,
                """
                DHVD 1,25-Dihydroxyvitamin D, Serum
                8822
                Specimen Requirements:
                First content.
                Patient Preparation: Patients taking aspirin should follow instructions.
                Transport Temperature:
                Frozen
                CPT Code Information:
                82652
                """)),
                MayoSourceDocument.STANDARD).get(0);

        MayoTestBlock sectioned = sectionDetector.detectSections(List.of(test), MayoSourceDocument.STANDARD).get(0);

        assertThat(sectioned.sections()).extracting(MayoSection::section)
                .containsExactly(
                        "GENERAL",
                        "SPECIMEN_REQUIREMENTS",
                        "PATIENT_PREPARATION",
                        "TRANSPORT_TEMPERATURE",
                        "CPT_CODE_INFORMATION");
        assertThat(sectioned.sections().get(2).text())
                .contains("Patient Preparation: Patients taking aspirin should follow instructions.");
    }

    @Test
    void sectionDetectionStaysWithinOneMayoTest() {
        List<MayoTestBlock> tests = testBoundaryDetector.detectTests(List.of(new MayoPage(
                5,
                """
                DHVD 1,25-Dihydroxyvitamin D, Serum
                8822
                Clinical Information:
                First content.
                SFUNG 1,3-Beta-D-Glucan (Fungitell), Serum
                604094
                Interpretation:
                Second content.
                """)),
                MayoSourceDocument.INTERPRETIVE);

        List<MayoTestBlock> sectioned = sectionDetector.detectSections(tests, MayoSourceDocument.INTERPRETIVE);

        assertThat(sectioned).hasSize(2);
        assertThat(sectioned.get(0).sections()).extracting(MayoSection::section)
                .containsExactly("GENERAL", "CLINICAL_INFORMATION");
        assertThat(sectioned.get(1).sections()).extracting(MayoSection::section)
                .containsExactly("GENERAL", "INTERPRETATION");
    }
}
