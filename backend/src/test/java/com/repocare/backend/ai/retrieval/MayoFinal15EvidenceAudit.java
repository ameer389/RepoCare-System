package com.repocare.backend.ai.retrieval;

import com.repocare.backend.ai.knowledge.mayo.MayoSourceDocument;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoKnowledgeSearchResult;
import java.util.Map;
import java.util.Set;
import java.util.Locale;
import java.util.regex.Pattern;

/** Offline audit oracle for this fixed batch, never production authorization or selector feedback.
 * Source ownership and question-specific content are assessed independently of registry acceptance.
 * Fail-closed labels describe observable evidence, not medical answer generation.
 */
final class MayoFinal15EvidenceAudit {
    private MayoFinal15EvidenceAudit() { }
    private static final Map<String, String> CBC = Map.of("HCT", "hematocrit", "LYMPH_ABS", "lymphocytes",
            "MONO_ABS", "monocytes", "EOS_ABS", "eosinophils", "BASO_ABS", "basophils");
    private static final Map<String, String> TESTS = Map.of("TOTAL_PROTEIN", "TP", "BUN", "BUN",
            "URIC_ACID", "URIC", "SODIUM", "NAS", "POTASSIUM", "KS", "CHLORIDE", "CL",
            "BICARBONATE", "HCO3", "CALCIUM", "CA", "PHOSPHORUS", "PHOS", "NON_HDL_C", "LPSC1");
    private static final Map<String, String> NAMES = Map.of("TP", "protein, total, serum",
            "BUN", "blood urea nitrogen (bun), serum", "URIC", "uric acid, serum", "NAS", "sodium, serum",
            "KS", "potassium, serum", "CL", "chloride, serum", "HCO3", "bicarbonate, serum",
            "CA", "calcium, total, serum", "PHOS", "phosphorus (inorganic), serum", "LPSC1", "lipid panel, serum");
    private static final Pattern HEADINGS = Pattern.compile(
            "(?m)^\\h*(hemoglobin|hematocrit|mcv|rdw|wbc|rbc|platelets|neutrophils|lymphocytes|monocytes|eosinophils|basophils)\\h*:?\\h*$");

    static String reason(String code, MedicalQuestionProfile.Intent intent, MayoKnowledgeSearchResult hit) {
        if (!CBC.containsKey(code) && !TESTS.containsKey(code)) return null; // Keep earlier diagnostic modes unchanged.
        String name = normalized(hit.testName());
        String text = normalized(hit.text());
        boolean cbc = CBC.containsKey(code);
        String expectedId = cbc ? "CBC" : TESTS.get(code);
        if (!expectedId.equals(hit.testId())) return "AUDIT_WRONG_TEST";
        if (has(name, "urine", "sweat", "tissue", "fluid", "subset", "activation", "function")
                || (cbc ? !name.contains("blood") : !name.contains("serum")))
            return "AUDIT_SPECIMEN_OR_SUBTYPE_MISMATCH";
        if (cbc ? !name.contains("complete blood") || !name.contains("cbc") : !NAMES.get(expectedId).equals(name))
            return "AUDIT_TEST_NAME_COLLISION";
        if (hit.biomarkerCode() != null && !hit.biomarkerCode().isBlank()
                && !code.equals(hit.biomarkerCode()) && !(cbc && "CBC".equals(hit.biomarkerCode())))
            return "AUDIT_CONFLICTING_BIOMARKER_METADATA";
        if (hit.sourceDocument() != MayoSourceDocument.INTERPRETIVE) return "AUDIT_WRONG_SOURCE_DOCUMENT";
        if (cbc) {
            if (intent != MedicalQuestionProfile.Intent.REFERENCE || !"REFERENCE_VALUES".equals(hit.section()))
                return "AUDIT_UNSUPPORTED_QUESTION_SECTION";
            var headings = HEADINGS.matcher(text);
            while (headings.find()) {
                if (!CBC.get(code).equals(headings.group(1))) continue;
                int start = headings.end();
                var next = HEADINGS.matcher(text);
                String subsection = text.substring(start, next.find(start) ? next.start() : text.length());
                if (has(subsection, "subset", "activation", "function", "urine", "tissue"))
                    return "AUDIT_SPECIMEN_OR_SUBTYPE_MISMATCH";
                if (code.equals("HCT")) return subsection.matches("(?s).*\\d.*%.*")
                        ? "AUDIT_BOUNDARY_MATCH" : "AUDIT_REFERENCE_UNITS_MISSING";
                if (has(subsection, "%", "percent")) return "AUDIT_PERCENT_NOT_ABSOLUTE";
                return Pattern.compile("\\bx\\s*10\\s*(?:\\(9\\)|\\^9)\\s*/\\s*l\\b").matcher(subsection).find()
                        ? "AUDIT_BOUNDARY_MATCH" : "AUDIT_REFERENCE_UNITS_MISSING";
            }
            return "AUDIT_NAMED_REFERENCE_SUBSECTION_MISSING";
        }
        String flat = text.replaceAll("\\s+", " ");
        if (code.equals("NON_HDL_C")) {
            if (intent != MedicalQuestionProfile.Intent.INTERPRETATION
                    || !Set.of("CLINICAL_INFORMATION", "INTERPRETATION").contains(hit.section()))
                return "AUDIT_UNSUPPORTED_QUESTION_SECTION";
            if (!Pattern.compile("\\bnon[-\\s]+hdl\\b").matcher(flat).find()
                    || Pattern.compile("\\bratios?\\b").matcher(flat).find())
                return "AUDIT_NEIGHBOR_OR_INCIDENTAL_CONTENT";
            return has(flat, "risk", "target", "goal", "elevated", "treatment", "atherogenic", "assessment")
                    ? "AUDIT_BOUNDARY_MATCH" : "AUDIT_INTERPRETATION_NOT_ESTABLISHED";
        }
        if (intent != MedicalQuestionProfile.Intent.DEFINITION
                || !(code.equals("BUN") ? Set.of("CLINICAL_INFORMATION", "USEFUL_FOR")
                    : Set.of("CLINICAL_INFORMATION", "USEFUL_FOR", "INTERPRETATION")).contains(hit.section()))
            return "AUDIT_UNSUPPORTED_QUESTION_SECTION";
        boolean identity = switch (code) {
            case "TOTAL_PROTEIN" -> has(flat, "total protein", "protein, total");
            case "BUN" -> has(flat, "urea nitrogen", "bun") && !flat.contains("ratio");
            case "URIC_ACID" -> flat.contains("uric acid") && !flat.contains("crystal");
            case "SODIUM" -> flat.contains("sodium") && !has(flat, "sodium chloride", "reagent");
            case "POTASSIUM" -> flat.contains("potassium") && !has(flat, "vitamin k", "reagent");
            case "CHLORIDE" -> flat.contains("chloride") && !has(flat, "chloride salts", "reagent");
            case "BICARBONATE" -> flat.contains("bicarbonate") && !has(flat, "pco2", "blood gas", "calculated");
            case "CALCIUM" -> has(flat, "total calcium", "calcium, total")
                    || (flat.contains("calcium") && flat.contains("bound") && flat.contains("ionized"));
            case "PHOSPHORUS" -> has(flat, "inorganic phosphate", "inorganic phosphorus");
            default -> false;
        };
        if (!identity) return "AUDIT_NEIGHBOR_OR_INCIDENTAL_CONTENT";
        // An identity label or numeric range alone is not a definition.
        if (Pattern.compile("\\b(is|are|measures?|represents?|includes?|contains?|consists?|reflects?|indicates?|produced|formed|product|cation|anion|electrolyte)\\b")
                .matcher(flat).find()) return "AUDIT_BOUNDARY_MATCH";
        // Correct owning source/analyte interpretation may supplement a definition, never replace it.
        if ("INTERPRETATION".equals(hit.section()) && has(flat, "symptoms", "risk", "diagnos", "elevated"))
            return "AUDIT_SUPPORTING_CONTEXT";
        return "AUDIT_DEFINITION_NOT_ESTABLISHED";
    }

    private static boolean has(String text, String... terms) {
        for (String term : terms) if (text.contains(term)) return true;
        return false;
    }
    private static String normalized(String text) {
        return text == null ? "" : text.toLowerCase(Locale.ROOT).replace('\u2010', '-').replace('\u2011', '-');
    }
}
