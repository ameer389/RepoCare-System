package com.repocare.backend.ai.retrieval;

import static org.assertj.core.api.Assertions.assertThat;
import com.repocare.backend.ai.knowledge.mayo.MayoSourceDocument;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoKnowledgeSearchResult;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

class MayoCanonicalSelectorRegistryTests {
    record Fixture(String code, String id, String name, String section,
            MedicalQuestionProfile.Intent intent, String text, String neighbor) { }

    static Stream<Fixture> fixtures() {
        return Stream.of(
                cbc("HCT", "HEMATOCRIT", "40-50%", "HEMOGLOBIN\n12-16 g/dL"),
                cbc("LYMPH_ABS", "LYMPHOCYTES", "0.95-3.07 x 10(9)/L", "LYMPHOCYTES\n20-40%"),
                cbc("MONO_ABS", "MONOCYTES", "0.2-0.8 x 10(9)/L", "MONOCYTES\n2-8%"),
                cbc("EOS_ABS", "EOSINOPHILS", "0.1-0.5 x 10(9)/L", "EOSINOPHILS\n1-4%"),
                cbc("BASO_ABS", "BASOPHILS", "0.0-0.1 x 10(9)/L", "BASOPHILS\n0-1%"),
                serum("SODIUM", "NAS", "Sodium, Serum", "Sodium is the primary extracellular cation.", "Na appears incidentally."),
                serum("POTASSIUM", "KS", "Potassium, Serum", "Potassium is the major intracellular cation.", "Vitamin K supports clotting."),
                serum("CHLORIDE", "CL", "Chloride, Serum", "Chloride is the major extracellular anion.", "Cl is an incidental abbreviation."),
                serum("BUN", "BUN", "Blood Urea Nitrogen (BUN), Serum", "Blood urea nitrogen (BUN) measures nitrogen.", "Urea is a metabolic product."),
                serum("URIC_ACID", "URIC", "Uric Acid, Serum", "Uric acid is a product of purine metabolism.", "Urea is a metabolic product."),
                serum("TOTAL_PROTEIN", "TP", "Protein, Total, Serum", "Serum total protein includes several fractions.", "Albumin is a serum protein."),
                serum("BICARBONATE", "HCO3", "Bicarbonate, Serum", "Serum bicarbonate indicates electrolyte balance.", "Calculated blood gas bicarbonate and pCO2."),
                serum("CALCIUM", "CA", "Calcium, Total, Serum", "Total calcium includes bound and free fractions.", "Ionized calcium is the free fraction."),
                serum("PHOSPHORUS", "PHOS", "Phosphorus (Inorganic), Serum", "Inorganic phosphate is the measured serum fraction.", "Alkaline phosphatase is an enzyme."),
                serum("NON_HDL_C", "LPSC1", "Lipid Panel, Serum", "LDL-C and VLDL-C together are called non-HDL cholesterol.", "HDL cholesterol is one fraction."));
    }
    static Fixture serum(String code, String id, String name, String text, String neighbor) {
        return new Fixture(code, id, name, "CLINICAL_INFORMATION", MedicalQuestionProfile.Intent.DEFINITION, text, neighbor);
    }
    static Fixture cbc(String code, String heading, String range, String neighbor) {
        return new Fixture(code, "CBC", "Complete Blood Cell Count (CBC) with Differential, Blood",
                "REFERENCE_VALUES", MedicalQuestionProfile.Intent.REFERENCE,
                heading + "\nAdults: " + range, neighbor);
    }

    @ParameterizedTest @MethodSource("fixtures")
    void exactSourceAcceptedWithNullProfileSpecimen(Fixture f) {
        assertThat(select(f, hit(f, f.id, f.name, f.text), f.intent)).hasSize(1);
    }

    @ParameterizedTest @MethodSource("fixtures")
    void wrongTestCannotBorrowCorrectContentOrBiomarkerMetadata(Fixture f) {
        assertThat(select(f, hit(f, "OTHER", f.name, f.text), f.intent)).isEmpty();
    }

    @ParameterizedTest @MethodSource("fixtures")
    void incompatibleSpecimenRejectedEvenWithExpectedId(Fixture f) {
        assertThat(select(f, hit(f, f.id, f.name + ", Urine", f.text), f.intent)).isEmpty();
    }

    @ParameterizedTest @MethodSource("fixtures")
    void nearNeighborContentDoesNotSubstitute(Fixture f) {
        assertThat(select(f, hit(f, f.id, f.name, f.neighbor), f.intent)).isEmpty();
    }

    @ParameterizedTest @MethodSource("fixtures")
    void genericContentAndUnsupportedPreparationRejected(Fixture f) {
        assertThat(select(f, hit(f, f.id, f.name, "Routine laboratory information."), f.intent)).isEmpty();
        assertThat(select(f, hit(f, f.id, f.name, f.text), MedicalQuestionProfile.Intent.PREPARATION)).isEmpty();
    }

    @ParameterizedTest @MethodSource("fixtures")
    void wrongSourceAndWrongSectionRejected(Fixture f) {
        var valid = hit(f, f.id, f.name, f.text);
        var wrongSource = new MayoKnowledgeSearchResult(valid.chunkId(), valid.source(), MayoSourceDocument.STANDARD,
                valid.sourceVersion(), valid.testId(), valid.testName(), valid.section(), 1, 1, 1,
                valid.biomarkerCode(), valid.panel(), valid.text(), "hash", 0.99);
        assertThat(select(f, wrongSource, f.intent)).isEmpty();
        var wrongSection = new MayoKnowledgeSearchResult(valid.chunkId(), valid.source(), valid.sourceDocument(),
                valid.sourceVersion(), valid.testId(), valid.testName(), "GENERAL", 1, 1, 1,
                valid.biomarkerCode(), valid.panel(), valid.text(), "hash", 0.99);
        assertThat(select(f, wrongSection, f.intent)).isEmpty();
    }

    @Test
    void cbcUnitsCannotBeBorrowedFromAdjacentCellOrHeadinglessContinuation() {
        var f = cbc("LYMPH_ABS", "LYMPHOCYTES", "1 x 10(9)/L", "");
        for (String text : List.of("LYMPHOCYTES\n20%\nMONOCYTES\n0.5 x 10(9)/L",
                "Adults: 1 x 10(9)/L", "LYMPHOCYTES\nGeneral differential count information."))
            assertThat(select(f, hit(f, f.id, f.name, text), f.intent)).isEmpty();
        fixtures().filter(c -> c.id.equals("CBC")).forEach(c -> assertThat(select(c, hit(c, c.id, c.name, c.text),
                MedicalQuestionProfile.Intent.DEFINITION)).isEmpty());
    }

    @Test
    void electrolytesRejectTestNameCollisionsEvenIfTestIdWasMisassigned() {
        for (var f : fixtures().filter(c -> Set.of("NAS", "KS", "CL").contains(c.id)).toList()) {
            String name = switch (f.code) {
                case "SODIUM" -> "Sodium Chloride, Serum";
                case "POTASSIUM" -> "Vitamin K, Serum";
                default -> "Chloride, Sweat";
            };
            assertThat(select(f, hit(f, f.id, name, f.text), f.intent)).isEmpty();
        }
    }

    @Test
    void bunAndUreaAreNotInterchangeableAndRatiosAreNotAnalytes() {
        var bun = fixtures().filter(f -> f.code.equals("BUN")).findFirst().orElseThrow();
        var urea = serum("UREA", "UREA", "Urea, Serum", "Urea information.", "");
        assertThat(select(bun, hit(urea, urea.id, urea.name, urea.text), bun.intent)).isEmpty();
        assertThat(select(urea, hit(bun, bun.id, bun.name, bun.text), urea.intent)).isEmpty();
        assertThat(select(bun, hit(bun, bun.id, bun.name, "BUN/creatinine ratio is a ratio."), bun.intent)).isEmpty();
        assertThat(select(bun, hit(bun, bun.id, bun.name, bun.text), MedicalQuestionProfile.Intent.INTERPRETATION)).isEmpty();
    }

    @Test
    void legitimateExcretionAndFractionDiscussionDoesNotChangeOwningSerumTest() {
        var uric = fixtures().filter(f -> f.code.equals("URIC_ACID")).findFirst().orElseThrow();
        assertThat(select(uric, hit(uric, uric.id, uric.name,
                "Uric acid is excreted in urine; this is serum uric acid information."), uric.intent)).hasSize(1);
        var protein = fixtures().filter(f -> f.code.equals("TOTAL_PROTEIN")).findFirst().orElseThrow();
        assertThat(select(protein, hit(protein, "ALB", "Albumin, Serum", "Albumin is a serum protein."), protein.intent)).isEmpty();
        assertThat(select(uric, hit(uric, uric.id, "Uric Acid Crystals, Urine", uric.text), uric.intent)).isEmpty();
    }

    @Test
    void mineralSubtypeMetadataOverridesEvenCorrectLookingContent() {
        for (var f : fixtures().filter(c -> Set.of("BICARBONATE", "CALCIUM", "PHOSPHORUS").contains(c.code)).toList()) {
            String wrongName = switch (f.code) {
                case "BICARBONATE" -> "Calculated Bicarbonate, Blood Gas";
                case "CALCIUM" -> "Calcium, Ionized, Serum";
                default -> "Alkaline Phosphatase, Serum";
            };
            assertThat(select(f, hit(f, f.id, wrongName, f.text), f.intent)).isEmpty();
        }
        var calcium = fixtures().filter(f -> f.code.equals("CALCIUM")).findFirst().orElseThrow();
        assertThat(select(calcium, hit(calcium, calcium.id, calcium.name,
                "In serum calcium is bound to proteins and is also present as free or ionized calcium."), calcium.intent)).hasSize(1);
    }

    @Test
    void nonHdlPreservesQualifierAndInterpretationButRejectsComponentsAndRatios() {
        var f = fixtures().filter(c -> c.code.equals("NON_HDL_C")).findFirst().orElseThrow();
        for (String text : List.of("HDL cholesterol information.", "LDL cholesterol information.",
                "VLDL cholesterol information.", "LDL and VLDL cholesterol.", "Non-HDL/HDL ratio."))
            assertThat(select(f, hit(f, f.id, f.name, text), f.intent)).isEmpty();
        var interpretation = new Fixture(f.code, f.id, f.name, "INTERPRETATION",
                MedicalQuestionProfile.Intent.INTERPRETATION, "Non-HDL cholesterol results can indicate lipid disorders.", "");
        assertThat(select(interpretation, hit(interpretation, f.id, f.name, interpretation.text), interpretation.intent)).hasSize(1);
        assertThat(select(f, hit(f, f.id, f.name, f.text), MedicalQuestionProfile.Intent.SPECIMEN)).isEmpty();
    }

    @Test
    void registryCoversExactlyTheFifteenAuditedCodes() {
        assertThat(MayoCanonicalSelectorRegistry.supportedCodes()).containsExactlyInAnyOrder(
                "HCT", "LYMPH_ABS", "MONO_ABS", "EOS_ABS", "BASO_ABS", "SODIUM", "POTASSIUM", "CHLORIDE",
                "BUN", "URIC_ACID", "TOTAL_PROTEIN", "BICARBONATE", "CALCIUM", "PHOSPHORUS", "NON_HDL_C");
        assertThat(fixtures().map(Fixture::code).toList()).containsExactlyInAnyOrderElementsOf(
                MayoCanonicalSelectorRegistry.supportedCodes());
    }

    @ParameterizedTest @MethodSource("fixtures")
    void actualCorpusNullBiomarkerMetadataIsSupportedButConflictingCodeIsNot(Fixture f) {
        var original = hit(f, f.id, f.name, f.text);
        var nullCode = new MayoKnowledgeSearchResult(original.chunkId(), original.source(), original.sourceDocument(),
                original.sourceVersion(), original.testId(), original.testName(), original.section(), 1, 1, 1,
                null, null, original.text(), "hash", 0.99);
        assertThat(select(f, nullCode, f.intent)).hasSize(1);
        var wrongCode = new MayoKnowledgeSearchResult(original.chunkId(), original.source(), original.sourceDocument(),
                original.sourceVersion(), original.testId(), original.testName(), original.section(), 1, 1, 1,
                "UNRELATED", f.code, original.text(), "hash", 0.99);
        assertThat(select(f, wrongCode, f.intent)).isEmpty();
    }

    @Test
    void newIdentitiesRetainGlobalComparisonCompletenessAndDiagnosticParity() {
        var sodium = fixtures().filter(c -> c.code.equals("SODIUM")).findFirst().orElseThrow();
        var potassium = fixtures().filter(c -> c.code.equals("POTASSIUM")).findFirst().orElseThrow();
        var request = MedicalQuestionProfile.fromValidated("Compare sodium and potassium",
                Set.of("SODIUM", "POTASSIUM"), MedicalQuestionProfile.Intent.DEFINITION, false, null, true);
        var selector = new MayoEvidenceSelector();
        var na = hit(sodium, sodium.id, sodium.name, sodium.text);
        var k = hit(potassium, potassium.id, potassium.name, potassium.text);
        assertThat(selector.select(request, List.of(na))).isEmpty();
        assertThat(selector.select(request, List.of(na, k))).containsExactly(na, k);
        assertThat(selector.diagnose(request, List.of(na))).singleElement().satisfies(d ->
                assertThat(d.reason()).isEqualTo("COMPARISON_INCOMPLETE"));
    }

    @ParameterizedTest @MethodSource("fixtures")
    void everyIdentityHasBoundedIntentCoverageAndConsistentDiagnostics(Fixture f) {
        var rule = MayoCanonicalSelectorRegistry.rule(f.code);
        var selector = new MayoEvidenceSelector();
        for (var intent : MedicalQuestionProfile.Intent.values()) {
            var profile = MedicalQuestionProfile.fromValidated("synthetic", Set.of(f.code), intent, false, null, false);
            var candidate = hit(f, f.id, f.name, f.text);
            if (!rule.coverage().containsKey(intent)) {
                assertThat(selector.select(profile, List.of(candidate))).as(f.code + " " + intent).isEmpty();
                assertThat(selector.diagnose(profile, List.of(candidate))).singleElement().satisfies(d ->
                        assertThat(d.reason()).isEqualTo("SECTION_NOT_RELEVANT"));
            }
        }
    }

    @Test
    void serumSpecimenCoverageUsesOnlyStandardSourceAndRejectsContradictorySpecimens() {
        fixtures().filter(f -> !Set.of("CBC", "LPSC1").contains(f.id)).forEach(f -> {
            var spec = new Fixture(f.code, f.id, f.name, "SPECIMEN_REQUIREMENTS",
                    MedicalQuestionProfile.Intent.SPECIMEN, "Preferred: Serum gel. Specimen: Serum.", "");
            var hit = new MayoKnowledgeSearchResult("spec", "MAYO", MayoSourceDocument.STANDARD, "fixture",
                    f.id, f.name, spec.section, 1, 1, 1, null, null, spec.text, "hash", 0.5);
            assertThat(select(spec, hit, spec.intent)).as(f.code).hasSize(1);
            var wrong = new MayoKnowledgeSearchResult("spec", "MAYO", MayoSourceDocument.STANDARD, "fixture",
                    f.id, f.name, spec.section, 1, 1, 1, null, null, "Collect urine instead of serum.", "hash", 0.5);
            assertThat(select(spec, wrong, spec.intent)).isEmpty();
        });
    }

    @Test
    void educationalSectionsAndMisleadingContentAreBounded() {
        var chloride = fixtures().filter(f -> f.code.equals("CHLORIDE")).findFirst().orElseThrow();
        assertThat(select(chloride, hit(chloride, chloride.id, chloride.name,
                "Chloride salts are used as reagents."), chloride.intent)).isEmpty();
        var uric = fixtures().filter(f -> f.code.equals("URIC_ACID")).findFirst().orElseThrow();
        assertThat(select(uric, hit(uric, uric.id, uric.name,
                "Uric acid crystals were examined."), uric.intent)).isEmpty();
        fixtures().filter(f -> !Set.of("CBC", "BUN").contains(f.id)).forEach(f -> {
            var interpretation = new Fixture(f.code, f.id, f.name, "INTERPRETATION",
                    MedicalQuestionProfile.Intent.INTERPRETATION, f.text, f.neighbor);
            assertThat(select(interpretation, hit(interpretation, f.id, f.name, f.text), interpretation.intent))
                    .as(f.code).hasSize(1);
        });
    }

    static List<MayoKnowledgeSearchResult> select(Fixture f, MayoKnowledgeSearchResult candidate,
            MedicalQuestionProfile.Intent intent) {
        return new MayoEvidenceSelector().select(MedicalQuestionProfile.fromValidated("synthetic question",
                Set.of(f.code), intent, false, null, false), List.of(candidate));
    }
    static MayoKnowledgeSearchResult hit(Fixture f, String id, String name, String text) {
        return new MayoKnowledgeSearchResult("synthetic", "MAYO", MayoSourceDocument.INTERPRETIVE,
                "fixture", id, name, f.section, 1, 1, 1, f.code, null, text, "hash", 0.99);
    }
}
