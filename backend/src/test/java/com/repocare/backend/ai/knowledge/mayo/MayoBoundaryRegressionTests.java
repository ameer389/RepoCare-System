package com.repocare.backend.ai.knowledge.mayo;

import static org.assertj.core.api.Assertions.*;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class MayoBoundaryRegressionTests {
    private final MayoTestBoundaryDetector detector = new MayoTestBoundaryDetector();

    @Test
    void billingDescriptionsAndCodeListsDoNotBecomeEmptyCatalogEntries() {
        var blocks = detector.detectTests(List.of(new MayoPage(1,
                "CPT Code Information:\n86355-B cells, total count\n86357-Natural killer cells, total count\n86356 x7 - Mononuclear cell antigen\n"
                + "NEXT Next Test\n123456\nSpecimen Requirements:\nFacts")), MayoSourceDocument.STANDARD);
        assertThat(blocks).extracting(MayoTestBlock::testId).containsExactly("NEXT");
    }

    @Test
    void preservesConfirmedEmptyCatalogEntryWithoutStealingNextTestsText() {
        var blocks = detector.detectTests(List.of(new MayoPage(1,
                "CPT Code Information:\n88381\nEMPTY Empty Add-On\n123456\nNEXT Next Test\n654321\nSpecimen Requirements:\nOnly next test facts")), MayoSourceDocument.STANDARD);
        assertThat(blocks).extracting(MayoTestBlock::testId).containsExactly("EMPTY", "NEXT");
        assertThat(blocks.get(0).lines()).hasSize(2);
        assertThat(blocks.get(1).lines()).extracting(MayoTextLine::text).contains("Only next test facts");
    }

    @Test
    void uppercaseTitleContinuationBeforeCatalogDoesNotStealIdentity() {
        var blocks = detector.detectTests(List.of(new MayoPage(1,
                "NEXT Long Assay With\nPCR Confirmation, Serum\n123456\nClinical Information:\nFacts")), MayoSourceDocument.INTERPRETIVE);
        assertThat(blocks).extracting(MayoTestBlock::testName).containsExactly("Long Assay With PCR Confirmation, Serum");
    }

    @Test
    void overlappingIdenticalFooterGlyphMustRemainAvailableForIdentityRecovery() {
        assertThat(MayoPageCleaner.footerRemainder("Current Ras Fof SSepGtemSber 4, 2026 800-533-1710 mayocliniclabs.com Page 1"))
                .isEqualTo("RFSGS");
    }

    @Test
    void uppercaseScientificContinuationIsNotAnIndependentHeaderWithoutItsOwnCatalog() {
        var blocks = detector.detectTests(List.of(new MayoPage(1,
                "NEXT\n12345678\nBCR::ABL1, mRNA Detection, Reverse Transcription-\nPCR (RT-PCR), Monitoring\nLeukemia, Bone Marrow\nClinical Information:\nFacts")), MayoSourceDocument.INTERPRETIVE);
        assertThat(blocks).extracting(MayoTestBlock::testName)
                .containsExactly("BCR::ABL1, mRNA Detection, Reverse Transcription-PCR (RT-PCR), Monitoring Leukemia, Bone Marrow");
    }

    @Test
    void footerBeforeFinalCatalogLineMustRecoverIdAndPreserveUppercaseTitle() {
        var pages = new MayoPageCleaner().cleanPages(List.of(new MayoPage(1,
                "PREV Previous Test\n654321\nSpecimen Requirements:\nFacts\n"
                + "Current Aas Bof SCepDtember 4, 2026 800-533-1710 mayocliniclabs.com Page 1\n123456"),
                new MayoPage(2, "CD4 Technical Assay, Blood\nSpecimen Requirements:\nNew facts")));
        var blocks = detector.detectTests(pages, MayoSourceDocument.STANDARD);
        assertThat(blocks).extracting(MayoTestBlock::testId).containsExactly("PREV", "ABCD");
        assertThat(blocks.get(1).testName()).isEqualTo("CD4 Technical Assay, Blood");
        assertThat(blocks.get(1).lines()).extracting(MayoTextLine::text)
                .containsExactly("ABCD", "123456", "CD4 Technical Assay, Blood", "Specimen Requirements:", "New facts");
    }

    @ParameterizedTest
    @ValueSource(strings = {"IF Additional, Professional Only (Bill Only)", "Factor V Bethesda Units, Plasma", "Pediatric Allergy Screen >8 Years, Serum",
            "Miscellaneous Center for Genetic Testing at St. Francis", "Miscellaneous GeneDx, Inc. Testing",
            "Misc. Seattle Children's Hospital Laboratories", "von Willebrand Factor, Plasma", "pH, Serum"})
    void legitimateTitlesCanContainUnitsComparatorsAbbreviationsOrLowercaseScientificPrefixes(String title) {
        var blocks = detector.detectTests(List.of(new MayoPage(1,
                "NEXT " + title + "\n123456\nReference Values:\nFacts")), MayoSourceDocument.INTERPRETIVE);
        assertThat(blocks).extracting(MayoTestBlock::testName).containsExactly(title);
    }

    @Test
    void abbreviatedTitleAtLineEndRemainsPartOfWrappedIdentity() {
        var blocks = detector.detectTests(List.of(new MayoPage(1,
                "NEXT Respiratory Profile (Florida S.\n123456 of Orlando), Serum\nSpecimen Requirements:\nFacts")), MayoSourceDocument.STANDARD);
        assertThat(blocks).extracting(MayoTestBlock::testName).containsExactly("Respiratory Profile (Florida S. of Orlando), Serum");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "HPV-18 may be referred to colposcopy\n16 and 18 may have repeat cytology",
            "CAG trinucleotide repeat in the gene. This repeat is polymorphic\n27 repeats is of unclear significance",
            "ESTIMATED Glomerular Filtration Rate\n> or =18 years old: > or =60 mL/min/BSA\n2021 CKD-EPI equation",
            "AND\n10 Unstained slides with sections of the tumor tissue.",
            "ALT 32 U/L\n123456", "BRCA1 is a gene\n123456", "IU/L units\n123456", "mg/dL units\n123456",
            "SPECIMEN Volume\n123456", "REFERENCE Values:\n123456",
            "BRCA1 Mutation study. Journal Name\n2016 Jan;2(3):20-30"})
    void medicalProseAndMeasurementsRemainContentEvenNearConfirmationHeading(String prose) {
        var blocks = detector.detectTests(List.of(new MayoPage(1,
                "PREV Previous Test\n123456\nClinical Information:\n" + prose + "\nReference Values:\nNone")),
                MayoSourceDocument.INTERPRETIVE);
        assertThat(blocks).extracting(MayoTestBlock::testId).containsExactly("PREV");
    }

    @Test
    void standaloneIdCatalogThenMultilineNameIsComplete() {
        var blocks = detector.detectTests(List.of(new MayoPage(1,
                "NEXT\n123456\nLong Medical Test\nName Continued\nClinical Information:\nFacts")), MayoSourceDocument.INTERPRETIVE);
        assertThat(blocks).extracting(MayoTestBlock::testName).containsExactly("Long Medical Test Name Continued");
    }

    @ParameterizedTest
    @ValueSource(strings = {"C8u1rr6e0n2t as of September", "Current 8a1s 6o0f S2eptember", "Current Aas Rof SBepOtemPber"})
    void restoresUnambiguousIdentityInterleavedAcrossFooterPrefix(String prefix) {
        String expected = prefix.contains("Rof") ? "ARBOP" : "81602";
        assertThat(MayoPageCleaner.footerRemainder(prefix + " 4, 2026 12:52 am CDT 800-533-1710 or mayocliniclabs.com Page 452"))
                .isEqualTo(expected);
    }

    @Test
    void preservesTextOnBothSidesOfOrdinaryInlineFooter() {
        var page = new MayoPage(1, "NEXT Current as of October 4, 2026 800-533-1710 mayocliniclabs.com Page 1 123456");
        assertThat(new MayoPageCleaner().cleanPages(List.of(page)).get(0).text()).isEqualTo("NEXT 123456");
    }

    @Test
    void catalogAndFirstHeadingCanSharePhysicalLineWithoutDuplicatingIt() {
        var blocks = detector.detectTests(List.of(new MayoPage(1,
                "NEXT Next Test\n123456 Clinical Information:\nMedical facts.")), MayoSourceDocument.INTERPRETIVE);
        assertThat(blocks).hasSize(1);
        var sections = new MayoSectionDetector().detectSections(blocks, MayoSourceDocument.INTERPRETIVE).get(0).sections();
        assertThat(sections).extracting(MayoSection::section).containsExactly("GENERAL", "CLINICAL_INFORMATION");
        assertThat(sections.stream().flatMap(s -> s.lines().stream()).toList()).isEqualTo(blocks.get(0).lines());
    }

    @Test
    void titleAfterCatalogAndPageBreakIsPartOfIdentity() {
        var blocks = detector.detectTests(List.of(new MayoPage(1,
                "TEST Long Test Name, Cell-Binding\n123456"), new MayoPage(2,
                "Assay, Serum (Non-\nOrderable)\nClinical Information:\nMedical facts.")), MayoSourceDocument.INTERPRETIVE);
        assertThat(blocks).hasSize(1);
        assertThat(blocks.get(0).testName()).isEqualTo("Long Test Name, Cell-Binding Assay, Serum (Non-Orderable)");
        assertThat(blocks.get(0).lines()).hasSize(6);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0584U", "0077U", "83020"})
    void precedingProcedureCodeCannotStealNextConfirmedIdentity(String procedureCode) {
        var blocks = detector.detectTests(List.of(new MayoPage(1,
                "PREV Previous Test\n123456\nCPT Code Information:\n" + procedureCode
                + "\nNEXT Next Test, Inc.\n654321\nSpecimen Minimum Volume: 1 mL\nTransport Temperature:\nFrozen")),
                MayoSourceDocument.STANDARD);
        assertThat(blocks).extracting(MayoTestBlock::testId).containsExactly("PREV", "NEXT");
        assertThat(blocks.get(1).testName()).isEqualTo("Next Test, Inc.");
        assertThat(blocks.get(0).lines()).extracting(MayoTextLine::text).contains(procedureCode);
    }

    @Test
    void footerCatalogCanBeInterleavedAcrossMoreThanOneFooterWord() {
        var cleaned = new MayoPageCleaner().cleanPages(List.of(new MayoPage(1,
                "TEST Test Name\nC6u0rr2e1n7t a2s of September 4, 2026 800-533-1710 mayocliniclabs.com Page 1")));
        assertThat(cleaned.get(0).text()).isEqualTo("TEST Test Name\n602172");
    }

    @Test
    void cleanerRecoversOnlyCatalogDigitsInterleavedWithCurrentFooterWord() {
        var cleaned = new MayoPageCleaner().cleanPages(List.of(
                new MayoPage(498, "BWOR\nC8u2rr8e4n0t as of September 4, 2026 800-533-1710 mayocliniclabs.com Page 497"),
                new MayoPage(499, "Blood Worm, IgE, Serum\nSpecimen Requirements:\nAllergen specimen")));
        assertThat(cleaned.get(0).text()).isEqualTo("BWOR\n82840");
        var blocks = detector.detectTests(cleaned, MayoSourceDocument.STANDARD);
        assertThat(blocks).extracting(MayoTestBlock::testId).containsExactly("BWOR");
        assertThat(blocks.get(0).testName()).isEqualTo("Blood Worm, IgE, Serum");
    }

    @Test
    void bloodWormIdentityAtPageEndMustNotLeakIntoBun() {
        var blocks = detector.detectTests(List.of(
                new MayoPage(498, "BUN Blood Urea Nitrogen (BUN), Serum\n81793\nSpecimen Requirements:\nBUN specimen\n84520\nBWOR\nCurrent www.mayocliniclabs.com Page 498"),
                new MayoPage(499, "Blood Worm, IgE, Serum\n82517\nSpecimen Requirements:\n0.5 mL for every 5 allergens requested")), MayoSourceDocument.STANDARD);
        assertThat(blocks).extracting(MayoTestBlock::testId).containsExactly("BUN", "BWOR");
        assertThat(blocks.get(0).lines()).extracting(MayoTextLine::text).doesNotContain("BWOR");
        assertThat(blocks.get(1).testName()).isEqualTo("Blood Worm, IgE, Serum");
        assertThat(blocks.get(1).pageStart()).isEqualTo(498);
        assertThat(blocks.get(1).pageEnd()).isEqualTo(499);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "LDLD Low-Density Lipoprotein (LDL) Cholesterol, Beta-\n606898 Quantification, Serum",
            "LDLD Low-Density Lipoprotein (LDL) Cholesterol, Beta-\nQuantification, Serum\n606898",
            "LDLD\nLow-Density Lipoprotein (LDL) Cholesterol, Beta-\n606898 Quantification, Serum",
            "LDLD\nLow-Density Lipoprotein (LDL) Cholesterol, Beta-\nQuantification, Serum\n606898"})
    void reconstructedTitlesAndCatalogContinuationBelongToNewBlock(String header) {
        var blocks = detector.detectTests(List.of(new MayoPage(1,
                "LORAZ Lorazepam (Ativan), Serum\n80459\nReference Values:\nLorazepam facts\n"
                        + header + "\nClinical Information:\nLow-density lipoprotein cholesterol")), MayoSourceDocument.INTERPRETIVE);
        assertThat(blocks).extracting(MayoTestBlock::testId).containsExactly("LORAZ", "LDLD");
        assertThat(blocks.get(1).testName()).isEqualTo("Low-Density Lipoprotein (LDL) Cholesterol, Beta-Quantification, Serum");
        assertThat(blocks.get(0).lines()).noneMatch(l -> l.text().contains("Lipoprotein"));
        assertThat(blocks.stream().flatMap(b -> b.lines().stream()).count())
                .isEqualTo(7 + header.split("\n").length - 1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"CPT Code Information:", "ALT is elevated in disease.", "BRCA1 is a gene.",
            "12345 Some reference", "IU/L units", "SPECIMEN Volume", "REFERENCE Values:", "ABCD Test-like Name"})
    void proseLabelsNumbersAndUnconfirmedNamesCannotBecomeTests(String line) {
        var blocks = detector.detectTests(List.of(new MayoPage(1,
                "ALT Alanine Aminotransferase, Serum\n8362\nClinical Information:\n" + line
                        + "\n12345\nSome ordinary explanatory prose.")), MayoSourceDocument.INTERPRETIVE);
        assertThat(blocks).extracting(MayoTestBlock::testId).containsExactly("ALT");
    }

    @Test
    void footerBetweenEachComponentAndCodeShapesKeepLineOwnership() {
        var pages = List.of(new MayoPage(1, "A1/B-C_9\nCurrent www.mayocliniclabs.com Page 1"),
                new MayoPage(2, "Page 2 of 3\nLong Test Name\nPart Two, Serum\n123456\nReference Values: none"));
        var blocks = detector.detectTests(pages, MayoSourceDocument.INTERPRETIVE);
        assertThat(blocks).hasSize(1);
        assertThat(blocks.get(0).testName()).isEqualTo("Long Test Name Part Two, Serum");
        assertThat(blocks.get(0).lines()).hasSize(7);
        var sections = new MayoSectionDetector().detectSections(blocks, MayoSourceDocument.INTERPRETIVE);
        assertThat(sections.get(0).sections()).extracting(MayoSection::section).contains("REFERENCE_VALUES");
    }
}
