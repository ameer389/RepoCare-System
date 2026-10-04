package com.repocare.backend.ai.retrieval;

import com.repocare.backend.ai.knowledge.mayo.MayoSourceDocument;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoKnowledgeSearchResult;
import java.util.Map;
import java.util.Set;
import java.util.Locale;
import java.util.function.Predicate;
import java.util.function.BiPredicate;
import java.util.regex.Pattern;

/** Bounded source rules, not an alias-based authorization list. Legacy rules stay in the selector. */
final class MayoCanonicalSelectorRegistry {
    private MayoCanonicalSelectorRegistry() { }

    private static final Pattern CBC_HEADING = Pattern.compile(
            "(?m)^\\h*(hemoglobin|hematocrit|mcv|rdw|wbc|rbc|platelets|neutrophils|lymphocytes|monocytes|eosinophils|basophils)\\h*:?\\h*$");
    private static final Pattern COUNT_UNIT = Pattern.compile("\\bx\\s*10\\s*(?:\\(9\\)|\\^9)\\s*/\\s*l\\b");

    private static final Map<String, Rule> RULES = Map.ofEntries(
            Map.entry("HCT", cbc("HCT", "hematocrit", true)),
            Map.entry("LYMPH_ABS", cbc("LYMPH_ABS", "lymphocytes", false)),
            Map.entry("MONO_ABS", cbc("MONO_ABS", "monocytes", false)),
            Map.entry("EOS_ABS", cbc("EOS_ABS", "eosinophils", false)),
            Map.entry("BASO_ABS", cbc("BASO_ABS", "basophils", false)),
            Map.entry("SODIUM", serum("SODIUM", "NAS", "sodium, serum", text -> token(text, "sodium"),
                    "sodium chloride")),
            Map.entry("POTASSIUM", serum("POTASSIUM", "KS", "potassium, serum", text -> token(text, "potassium"),
                    "vitamin k")),
            Map.entry("CHLORIDE", serum("CHLORIDE", "CL", "chloride, serum",
                    text -> token(text, "chloride") && !contains(text, "chloride salts", "reagent"),
                    "sodium chloride", "potassium chloride")),
            Map.entry("BUN", bun()),
            Map.entry("URIC_ACID", serum("URIC_ACID", "URIC", "uric acid, serum",
                    text -> text.contains("uric acid") && !text.contains("crystal"), "crystal", "ratio")),
            Map.entry("TOTAL_PROTEIN", serum("TOTAL_PROTEIN", "TP", "protein, total, serum",
                    text -> contains(text, "total protein", "protein, total"), "fraction", "ratio")),
            Map.entry("BICARBONATE", serum("BICARBONATE", "HCO3", "bicarbonate, serum",
                    text -> token(text, "bicarbonate") && !contains(text, "pco2", "blood gas", "calculated"),
                    "pco2", "blood gas", "calculated")),
            Map.entry("CALCIUM", serum("CALCIUM", "CA", "calcium, total, serum",
                    text -> contains(text, "total calcium", "calcium, total")
                            || (token(text, "calcium") && text.contains("bound") && text.contains("ionized")),
                    "ionized", "ratio")),
            Map.entry("PHOSPHORUS", serum("PHOSPHORUS", "PHOS", "phosphorus (inorganic), serum",
                    text -> contains(text, "inorganic phosphate", "inorganic phosphorus"),
                    "phosphatase")),
            Map.entry("NON_HDL_C", nonHdl()));

    static Set<String> supportedCodes() { return RULES.keySet(); }
    static Rule rule(String canonical) { return RULES.get(canonical); }

    /** Each gate has an independent role; all must pass. A failed registered rule never falls back. */
    record Rule(Set<String> testIds, Predicate<String> metadataIdentity,
            BiPredicate<MedicalQuestionProfile.Intent, String> contentIdentity, Predicate<String> specimenSubtype,
            Predicate<MayoKnowledgeSearchResult> collision,
            Map<MedicalQuestionProfile.Intent, Map<MayoSourceDocument, Set<String>>> coverage) {
        String rejection(MedicalQuestionProfile.Intent intent, MayoKnowledgeSearchResult hit) {
            if (!testIds.contains(hit.testId()) || !metadataIdentity.test(normalize(hit.testName())))
                return "BIOMARKER_MISMATCH";
            if (!specimenSubtype.test(normalize(hit.testName()))) return "SPECIMEN_MISMATCH";
            if (collision.test(hit)) return "BIOMARKER_MISMATCH";
            var sources = coverage.get(intent);
            if (sources == null || !sources.getOrDefault(hit.sourceDocument(), Set.of()).contains(hit.section()))
                return "SECTION_NOT_RELEVANT";
            if (!contentIdentity.test(intent, normalize(hit.text()))) return "BIOMARKER_MISMATCH";
            return null;
        }
    }

    private static Rule cbc(String canonical, String heading, boolean hematocrit) {
        return new Rule(Set.of("CBC"), name -> name.contains("complete blood") && token(name, "cbc"),
                (intent, text) -> tableSupports(text, heading, hematocrit),
                name -> token(name, "blood") && !contains(name, "urine", "serum", "tissue", "fluid"),
                hit -> contains(normalize(hit.testName()), "subset", "activation", "function")
                        || conflictingCode(hit, canonical),
                Map.of(MedicalQuestionProfile.Intent.REFERENCE,
                        Map.of(MayoSourceDocument.INTERPRETIVE, Set.of("REFERENCE_VALUES"))));
    }

    private static Rule serum(String canonical, String testId, String verifiedName,
            Predicate<String> content, String... forbiddenNames) {
        return new Rule(Set.of(testId), name -> verifiedName.equals(name),
                (intent, text) -> intent == MedicalQuestionProfile.Intent.SPECIMEN
                        ? token(text, "serum") && !contains(text, "urine", "sweat", "tissue", "body fluid")
                        : content.test(text.replaceAll("\\s+", " ")),
                name -> token(name, "serum") && !contains(name, "urine", "sweat", "fluid", "tissue"),
                hit -> contains(normalize(hit.testName()), forbiddenNames) || conflictingCode(hit, canonical),
                serumCoverage());
    }

    private static Map<MedicalQuestionProfile.Intent, Map<MayoSourceDocument, Set<String>>> serumCoverage() {
        return Map.of(
                MedicalQuestionProfile.Intent.DEFINITION, Map.of(MayoSourceDocument.INTERPRETIVE,
                        Set.of("CLINICAL_INFORMATION", "USEFUL_FOR", "INTERPRETATION")),
                MedicalQuestionProfile.Intent.INTERPRETATION, Map.of(MayoSourceDocument.INTERPRETIVE,
                        Set.of("CLINICAL_INFORMATION", "USEFUL_FOR", "INTERPRETATION")),
                MedicalQuestionProfile.Intent.REFERENCE, Map.of(MayoSourceDocument.INTERPRETIVE,
                        Set.of("REFERENCE_VALUES")),
                MedicalQuestionProfile.Intent.SPECIMEN, Map.of(MayoSourceDocument.STANDARD,
                        Set.of("SPECIMEN_REQUIREMENTS", "COLLECTION_INSTRUCTIONS")));
    }

    private static Rule bun() {
        var base = serum("BUN", "BUN", "blood urea nitrogen (bun), serum",
                text -> (token(text, "bun") || text.contains("urea nitrogen")) && !text.contains("ratio"),
                "ratio");
        // Audit verifies definition/reference/specimen only; no interpretation enablement inferred.
        return new Rule(base.testIds(), base.metadataIdentity(), base.contentIdentity(), base.specimenSubtype(),
                base.collision(), Map.of(
                        MedicalQuestionProfile.Intent.DEFINITION, Map.of(MayoSourceDocument.INTERPRETIVE,
                                Set.of("CLINICAL_INFORMATION", "USEFUL_FOR")),
                        MedicalQuestionProfile.Intent.REFERENCE, base.coverage().get(MedicalQuestionProfile.Intent.REFERENCE),
                        MedicalQuestionProfile.Intent.SPECIMEN, base.coverage().get(MedicalQuestionProfile.Intent.SPECIMEN)));
    }

    private static Rule nonHdl() {
        return new Rule(Set.of("LPSC1"), name -> name.equals("lipid panel, serum"),
                (intent, text) -> Pattern.compile("\\bnon[-\\s]+hdl\\b").matcher(text).find()
                        && !token(text, "ratio") && !token(text, "ratios"),
                name -> token(name, "serum") && !contains(name, "urine", "fluid", "tissue"),
                hit -> contains(normalize(hit.testName()), "ratio", "direct") || conflictingCode(hit, "NON_HDL_C"),
                Map.of(
                        MedicalQuestionProfile.Intent.DEFINITION, Map.of(MayoSourceDocument.INTERPRETIVE,
                                Set.of("CLINICAL_INFORMATION")),
                        MedicalQuestionProfile.Intent.INTERPRETATION, Map.of(MayoSourceDocument.INTERPRETIVE,
                                Set.of("CLINICAL_INFORMATION", "INTERPRETATION")),
                        MedicalQuestionProfile.Intent.REFERENCE, Map.of(MayoSourceDocument.INTERPRETIVE,
                                Set.of("REFERENCE_VALUES"))));
    }

    // Headings are retained by MayoKnowledgeChunker. Never borrow another subsection's units,
    // or infer identity for a continuation chunk whose heading was lost at a chunk boundary.
    private static boolean tableSupports(String text, String heading, boolean hematocrit) {
        var headings = CBC_HEADING.matcher(text);
        while (headings.find()) {
            if (!heading.equals(headings.group(1))) continue;
            int start = headings.end();
            var next = CBC_HEADING.matcher(text);
            int end = next.find(start) ? next.start() : text.length();
            String section = text.substring(start, end);
            if (contains(section, "subset", "activation", "function", "urine", "tissue")) continue;
            if (hematocrit ? section.contains("%") : COUNT_UNIT.matcher(section).find()
                    && !section.contains("%") && !section.contains("percent")) return true;
        }
        return false;
    }

    private static boolean conflictingCode(MayoKnowledgeSearchResult hit, String canonical) {
        return hit.biomarkerCode() != null && !hit.biomarkerCode().isBlank()
                && !canonical.equals(hit.biomarkerCode())
                && !("CBC".equals(hit.testId()) && "CBC".equals(hit.biomarkerCode()));
    }

    private static boolean token(String text, String value) {
        return Pattern.compile("(?<![a-z0-9])" + Pattern.quote(value) + "(?![a-z0-9])").matcher(text).find();
    }
    private static boolean contains(String text, String... terms) {
        for (String term : terms) if (text.contains(term)) return true;
        return false;
    }
    private static String normalize(String text) {
        return text == null ? "" : text.toLowerCase(Locale.ROOT).replace('\u2011', '-').replace('\u2010', '-');
    }
}
