package com.repocare.backend.ai.retrieval;

import com.repocare.backend.ai.knowledge.mayo.persistence.MayoKnowledgeSearchResult;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Lightweight evidence gate over vector candidates; it does not infer medical facts. */
final class MayoEvidenceSelector {

    private static final int OUTPUT_LIMIT = 5;
    private static final Set<String> OPERATIONAL_SECTIONS = Set.of(
            "specimen requirements", "collection instructions", "transport temperature",
            "specimen stability information", "cpt code information");

    List<MayoKnowledgeSearchResult> select(MedicalQuestionProfile question,
            List<MayoKnowledgeSearchResult> candidates) {
        if (question.topicIds().isEmpty() || question.materiallyAmbiguous()
                || candidates == null || candidates.isEmpty()) return List.of();
        List<Scored> scored = new ArrayList<>();
        for (int index = 0; index < candidates.size(); index++) {
            MayoKnowledgeSearchResult candidate = candidates.get(index);
            int score = score(question, candidate);
            if (score >= 0) scored.add(new Scored(candidate, score, index));
        }
        scored.sort(Comparator.comparingInt(Scored::score).reversed().thenComparingInt(Scored::originalRank));
        List<MayoKnowledgeSearchResult> selected = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Scored item : scored) {
            String identity = normalize(item.result().testId()) + "|" + normalize(item.result().testName())
                    + "|" + normalize(item.result().section()) + "|" + normalize(item.result().text());
            if (seen.add(identity)) selected.add(item.result());
            if (selected.size() == OUTPUT_LIMIT) break;
        }
        // The audited fasting/random source is partial. Retain compatible random evidence without
        // claiming fasting support; other comparisons keep their existing all-topics gate.
        if (!isFastingRandomComparison(question) && question.topicIds().size() > 1 && question.topicIds().stream()
                .anyMatch(topic -> selected.stream().noneMatch(result -> supportsTopic(question, topic, result)))) {
            return List.of();
        }
        return List.copyOf(selected);
    }

    /** Diagnostic projection of the existing gate. This method does not alter selection decisions. */
    List<CandidateDiagnostic> diagnose(MedicalQuestionProfile question,
            List<MayoKnowledgeSearchResult> candidates) {
        if (candidates == null || candidates.isEmpty()) return List.of();
        List<MayoKnowledgeSearchResult> selected = select(question, candidates);
        List<CandidateDiagnostic> diagnostics = new ArrayList<>();
        Set<String> seenEligible = new HashSet<>();
        boolean incompleteComparison = question.topicIds().size() > 1 && selected.isEmpty()
                && candidates.stream().anyMatch(candidate -> score(question, candidate) >= 0);
        for (MayoKnowledgeSearchResult candidate : candidates) {
            Set<String> matched = new java.util.LinkedHashSet<>();
            for (String topic : question.topicIds()) if (supportsTopic(question, topic, candidate)) matched.add(topic);
            int candidateScore = score(question, candidate);
            boolean accepted = selected.contains(candidate);
            String reason = accepted ? "ACCEPTED" : rejectionReason(question, candidate, candidateScore,
                    incompleteComparison, seenEligible);
            diagnostics.add(new CandidateDiagnostic(candidate, accepted, reason, Set.copyOf(matched)));
            if (candidateScore >= 0) seenEligible.add(identity(candidate));
        }
        return List.copyOf(diagnostics);
    }

    private String rejectionReason(MedicalQuestionProfile question, MayoKnowledgeSearchResult result,
            int candidateScore, boolean incompleteComparison, Set<String> seenEligible) {
        if (question.topicIds().isEmpty() || question.materiallyAmbiguous()) return "OTHER_SELECTOR_REJECTION";
        String metadata = normalize(result.testId()) + " " + normalize(result.testName()) + " "
                + normalize(result.biomarkerCode()) + " " + normalize(result.panel());
        String section = normalize(result.section()).replace('_', ' ');
        String text = normalize(result.text());
        if ("general".equals(section) && text.length() < 120) return "GENERIC_EVIDENCE";
        if (question.topicIds().stream().noneMatch(topic -> supportsTopic(question, topic, result))) {
            if (question.topicIds().stream().map(MedicalQuestionProfile::canonicalIdentity)
                    .map(MayoCanonicalSelectorRegistry::rule).filter(java.util.Objects::nonNull)
                    .anyMatch(rule -> "SECTION_NOT_RELEVANT".equals(rule.rejection(question.intent(), result))))
                return "SECTION_NOT_RELEVANT";
            return metadata.contains("fghtp") || metadata.contains("ghrelin")
                    ? "CROSS_TEST_CONTAMINATION" : "BIOMARKER_MISMATCH";
        }
        if (conflictingMeasurement(question.topicIds(), metadata)) return "BIOMARKER_MISMATCH";
        if (conflictingSpecimen(question.specimen(), metadata, text)) return "SPECIMEN_MISMATCH";
        if (question.intent() == MedicalQuestionProfile.Intent.PREPARATION
                && preparationScore(section, text) < 0) return "PREPARATION_MISMATCH";
        if (candidateScore < 0) return "SECTION_NOT_RELEVANT";
        if (incompleteComparison) return "COMPARISON_INCOMPLETE";
        if (seenEligible.contains(identity(result))) return "DUPLICATE_EVIDENCE";
        return "OUTPUT_LIMIT";
    }

    private String identity(MayoKnowledgeSearchResult result) {
        return normalize(result.testId()) + "|" + normalize(result.testName()) + "|"
                + normalize(result.section()) + "|" + normalize(result.text());
    }

    private int score(MedicalQuestionProfile question, MayoKnowledgeSearchResult result) {
        String metadata = normalize(result.testId()) + " " + normalize(result.testName()) + " "
                + normalize(result.biomarkerCode()) + " " + normalize(result.panel());
        String section = normalize(result.section()).replace('_', ' ');
        String text = normalize(result.text());

        if ("general".equals(section) && text.length() < 120) return -1;

        int identityScore = question.topicIds().stream().anyMatch(topic -> supportsTopic(question, topic, result)) ? 8 : -1;
        if (identityScore < 0) return -1;
        if (conflictingMeasurement(question.topicIds(), metadata)) return -1;
        if (conflictingSpecimen(question.specimen(), metadata, text)) return -1;

        // Use section identity, not incidental handling words in otherwise medical evidence.
        boolean explanation = question.intent() == MedicalQuestionProfile.Intent.DEFINITION
                || question.intent() == MedicalQuestionProfile.Intent.INTERPRETATION
                || question.intent() == MedicalQuestionProfile.Intent.GENERAL;
        if (explanation && OPERATIONAL_SECTIONS.contains(section)) return -1;

        int intentScore = switch (question.intent()) {
            case PREPARATION -> preparationScore(section, text);
            case SPECIMEN -> containsAny(section, "specimen", "requirements", "collection") ? 5 : 0;
            case REFERENCE -> containsAny(section, "reference", "values", "range")
                    || containsAny(text, "reference range", "reference value", "normal range") ? 5 : 0;
            case INTERPRETATION -> containsAny(section, "interpret", "clinical information", "useful") ? 4 : 0;
            case DEFINITION -> containsAny(section, "clinical information", "overview", "useful", "interpret") ? 3 : 0;
            case GENERAL -> 1;
        };
        if (question.intent() == MedicalQuestionProfile.Intent.PREPARATION && intentScore < 0) return -1;
        if (question.intent() != MedicalQuestionProfile.Intent.GENERAL && intentScore <= 0) return -1;
        return identityScore + intentScore - ("general".equals(section) ? 2 : 0);
    }

    private int preparationScore(String section, String text) {
        // Sample processing is not patient preparation evidence.
        boolean patientRequirement = containsAny(text, "fasting", "fast for", "do not eat", "no food",
                "patient preparation", "patient should", "patient must", "not required to fast");
        if (!patientRequirement) return -1;
        int score = containsAny(section, "patient preparation", "preparation") ? 7 : 4;
        if (containsAny(text, "centrifuge", "aliquot", "refrigerate", "transport", "separate serum")) score -= 3;
        return score;
    }

    private boolean supportsTopic(MedicalQuestionProfile question, String topic, MayoKnowledgeSearchResult result) {
        if (Set.of("GLUCOSE_FASTING", "GLUCOSE_RANDOM").contains(topic)) {
            return compatibleGlucose(question.intent(), topic, result);
        }
        var rule = MayoCanonicalSelectorRegistry.rule(MedicalQuestionProfile.canonicalIdentity(topic));
        if (rule != null) return rule.rejection(question.intent(), result) == null;
        String metadata = normalize(result.testId()) + " " + normalize(result.testName()) + " "
                + normalize(result.biomarkerCode()) + " " + normalize(result.panel());
        String text = normalize(result.text());
        if ("UREA".equals(topic) && (token(metadata, "bun") || metadata.contains("nitrogen")
                || metadata.contains("ratio") || token(text, "bun") || text.contains("urea nitrogen"))) return false;
        if (metadataMatches(topic, metadata, text)) return true;
        return isBroadPanelFor(topic, metadata) && broadPanelContentSupports(topic, text);
    }

    private boolean isFastingRandomComparison(MedicalQuestionProfile question) {
        return question.comparison()
                && question.topicIds().equals(Set.of("GLUCOSE_FASTING", "GLUCOSE_RANDOM"));
    }

    private boolean compatibleGlucose(MedicalQuestionProfile.Intent intent, String topic, MayoKnowledgeSearchResult result) {
        // Ownership must be established by the test name, never incidental words in its text,
        // a panel label, or a requested specimen that may be absent from a validated profile.
        String name = normalize(result.testName());
        boolean fasting = "GLUCOSE_FASTING".equals(topic);
        return containsAny(name, "glucose", "blood sugar")
                && containsAny(name, "serum", "plasma", "blood")
                && !containsAny(name, "urine", "fluid", "csf", "spinal", "saliva", "sweat", "tissue", "ghrelin")
                && (name.contains(fasting ? "fasting" : "random")
                        || (fasting && intent == MedicalQuestionProfile.Intent.PREPARATION
                                && normalize(result.text()).contains("fasting glucose")))
                && !name.contains(fasting ? "random" : "fasting")
                && !containsAny(normalize(result.testId()), "fghtp", "glbf", "glur1", "glsf")
                && (result.biomarkerCode() == null || result.biomarkerCode().isBlank()
                        || topic.equals(result.biomarkerCode()));
    }

    private boolean metadataMatches(String topic, String metadata, String text) {
        return switch (topic) {
            case "ALT" -> token(metadata, "alt") || metadata.contains("alanine aminotransferase");
            case "AST" -> token(metadata, "ast") || metadata.contains("aspartate aminotransferase");
            case "HEMOGLOBIN" -> containsAny(metadata, "hemoglobin", "haemoglobin") || token(metadata, "hgb");
            case "MCV" -> token(metadata, "mcv") || containsAny(metadata,
                    "mean corpuscular volume", "mean cell volume");
            case "RDW_CV" -> rdwCvMatches(metadata);
            case "ANC" -> containsAny(metadata, "absolute neutrophil", "neutrophil absolute",
                    "neutrophils, absolute", "absolute neutrophils") || token(metadata, "anc");
            case "WBC" -> metadata.contains("white blood cell") || token(metadata, "wbc");
            case "RBC" -> metadata.contains("red blood cell") || token(metadata, "rbc");
            case "PLATELETS" -> metadata.contains("platelet") || token(metadata, "plt");
            case "BILIRUBIN_DIRECT" -> containsAny(metadata, "direct bilirubin", "conjugated bilirubin");
            case "BILIRUBIN_TOTAL" -> containsAny(metadata, "total bilirubin", "bilirubin total");
            case "BILIRUBIN" -> metadata.contains("bilirubin")
                    && !containsAny(metadata, "direct bilirubin", "total bilirubin");
            case "ALP" -> metadata.contains("alkaline phosphatase") || token(metadata, "alp");
            case "GGT" -> token(metadata, "ggt") || token(metadata, "ggtp") || containsAny(metadata,
                    "gamma-glutamyltransferase", "gamma-glutamyl transferase", "gamma glutamyl transferase");
            case "ALBUMIN" -> metadata.contains("albumin");
            case "CREATININE_CLEARANCE" -> metadata.contains("creatinine clearance");
            case "CREATININE" -> metadata.contains("creatinine") && !metadata.contains("creatinine clearance");
            case "EGFR" -> token(metadata, "egfr") || metadata.contains("glomerular filtration rate");
            case "UREA" -> token(metadata, "urea") && !token(metadata, "bun") && !metadata.contains("nitrogen");
            case "LDL" -> token(metadata, "ldl") || containsAny(metadata, "low density lipoprotein",
                    "low-density lipoprotein");
            case "HDL" -> token(metadata, "hdl") || containsAny(metadata, "high density lipoprotein",
                    "high-density lipoprotein");
            case "TRIGLYCERIDES" -> metadata.contains("triglyceride");
            case "CHOLESTEROL_TOTAL" -> containsAny(metadata, "total cholesterol", "cholesterol total");
            case "CHOLESTEROL" -> metadata.contains("cholesterol")
                    && !containsAny(metadata, "ldl", "hdl", "total cholesterol");
            case "GLUCOSE_FASTING" -> containsAny(metadata, "glucose", "blood sugar")
                    && !metadata.contains("random") && (metadata.contains("fasting") || text.contains("fasting"));
            case "GLUCOSE_RANDOM" -> containsAny(metadata, "glucose", "blood sugar")
                    && !metadata.contains("fasting") && (metadata.contains("random") || text.contains("random"));
            case "HBA1C" -> token(metadata, "hba1c") || token(metadata, "a1c")
                    || metadata.contains("glycated hemoglobin");
            case "GLUCOSE" -> containsAny(metadata, "glucose", "blood sugar");
            default -> false;
        };
    }

    private boolean isBroadPanelFor(String topic, String metadata) {
        boolean cbc = token(metadata, "cbc") || metadata.contains("complete blood count");
        if (cbc && Set.of("HEMOGLOBIN", "MCV", "RDW_CV", "ANC", "WBC", "RBC", "PLATELETS").contains(topic)) {
            return true;
        }
        boolean lipidPanel = metadata.contains("lipid panel") || metadata.contains("lipid profile");
        return lipidPanel && Set.of("LDL", "HDL", "TRIGLYCERIDES", "CHOLESTEROL_TOTAL").contains(topic);
    }

    private boolean broadPanelContentSupports(String topic, String text) {
        return switch (topic) {
            case "RDW_CV" -> rdwCvMatches(text);
            case "ANC" -> containsAny(text, "absolute neutrophil count", "absolute neutrophils",
                    "neutrophils, absolute", "neutrophil absolute");
            default -> contentIdentityMatches(topic, text);
        };
    }

    private boolean contentIdentityMatches(String topic, String text) {
        return switch (topic) {
                case "ALT" -> token(text, "alt") || text.contains("alanine aminotransferase");
                case "AST" -> token(text, "ast") || text.contains("aspartate aminotransferase");
                case "HEMOGLOBIN" -> containsAny(text, "hemoglobin", "haemoglobin", "hgb");
                case "MCV" -> token(text, "mcv") || containsAny(text,
                        "mean corpuscular volume", "mean cell volume");
                case "RDW_CV" -> rdwCvMatches(text);
                case "ANC" -> containsAny(text, "absolute neutrophil", "neutrophil absolute") || token(text, "anc");
                case "WBC" -> containsAny(text, "white blood cell") || token(text, "wbc");
                case "RBC" -> containsAny(text, "red blood cell") || token(text, "rbc");
                case "PLATELETS" -> containsAny(text, "platelet") || token(text, "plt");
                case "BILIRUBIN_DIRECT" -> text.contains("direct bilirubin") || text.contains("conjugated bilirubin");
                case "BILIRUBIN_TOTAL" -> text.contains("total bilirubin") || text.contains("bilirubin total");
                case "BILIRUBIN" -> text.contains("bilirubin");
                case "ALP" -> text.contains("alkaline phosphatase") || token(text, "alp");
                case "GGT" -> token(text, "ggt") || token(text, "ggtp") || containsAny(text,
                        "gamma-glutamyltransferase", "gamma-glutamyl transferase", "gamma glutamyl transferase");
                case "ALBUMIN" -> text.contains("albumin");
                case "CREATININE_CLEARANCE" -> text.contains("creatinine clearance");
                case "CREATININE" -> text.contains("creatinine") && !text.contains("creatinine clearance");
                case "EGFR" -> token(text, "egfr") || text.contains("glomerular filtration rate");
                case "UREA" -> token(text, "urea") && !token(text, "bun") && !text.contains("nitrogen");
                case "LDL" -> token(text, "ldl") || text.contains("low density lipoprotein")
                        || text.contains("low-density lipoprotein");
                case "HDL" -> token(text, "hdl") || text.contains("high density lipoprotein")
                        || text.contains("high-density lipoprotein");
                case "TRIGLYCERIDES" -> text.contains("triglyceride");
                case "CHOLESTEROL_TOTAL" -> text.contains("total cholesterol") || text.contains("cholesterol total");
                case "CHOLESTEROL" -> text.contains("cholesterol");
                case "GLUCOSE_FASTING" -> text.contains("fasting") && containsAny(text, "glucose", "blood sugar");
                case "GLUCOSE_RANDOM" -> text.contains("random") && containsAny(text, "glucose", "blood sugar");
                case "HBA1C" -> token(text, "hba1c") || token(text, "a1c") || text.contains("glycated hemoglobin");
                case "GLUCOSE" -> containsAny(text, "glucose", "blood sugar");
                default -> false;
        };
    }

    private boolean conflictingMeasurement(Set<String> topics, String text) {
        if (topics.contains("CREATININE") && text.contains("creatinine clearance")) return true;
        if (topics.contains("BILIRUBIN_DIRECT") && text.contains("total bilirubin")
                && !text.contains("direct bilirubin")) return true;
        if (topics.contains("BILIRUBIN_TOTAL") && text.contains("direct bilirubin")
                && !text.contains("total bilirubin")) return true;
        if (topics.contains("GLUCOSE_FASTING") && !topics.contains("GLUCOSE_RANDOM") && text.contains("random glucose") && !text.contains("fasting")) return true;
        if (topics.contains("GLUCOSE_RANDOM") && !topics.contains("GLUCOSE_FASTING") && text.contains("fasting glucose") && !text.contains("random")) return true;
        return false;
    }

    private boolean rdwCvMatches(String text) {
        return containsAny(text, "rdw-cv", "rdw cv", "rdwcv")
                || (containsAny(text, "red cell distribution width", "red blood cell distribution width")
                        && text.contains("coefficient of variation"));
    }

    private boolean conflictingSpecimen(String expected, String metadata, String text) {
        if (expected == null || "BLOOD".equals(expected)) return false;
        boolean metadataUrineOnly = metadata.contains("urine")
                && !containsAny(metadata, "serum", "plasma", "blood");
        boolean metadataBloodOnly = containsAny(metadata, "serum", "plasma", "blood")
                && !metadata.contains("urine");
        if (("URINE".equals(expected) && metadataBloodOnly)
                || (("SERUM".equals(expected) || "PLASMA".equals(expected)) && metadataUrineOnly)) {
            return true;
        }
        boolean urineOnly = text.contains("urine") && !containsAny(text, "serum", "plasma", "blood");
        boolean serumOnly = containsAny(text, "serum", "plasma", "blood") && !text.contains("urine");
        return ("URINE".equals(expected) && serumOnly) || (("SERUM".equals(expected) || "PLASMA".equals(expected)) && urineOnly);
    }

    private boolean token(String text, String token) {
        return java.util.regex.Pattern.compile("(?:^|[^a-z0-9])"
                + java.util.regex.Pattern.quote(token) + "(?:$|[^a-z0-9])").matcher(text).find();
    }

    private boolean containsAny(String text, String... values) {
        for (String value : values) if (text.contains(value)) return true;
        return false;
    }

    private String normalize(String value) { return value == null ? "" : value.toLowerCase(Locale.ROOT); }

    private record Scored(MayoKnowledgeSearchResult result, int score, int originalRank) { }

    record CandidateDiagnostic(MayoKnowledgeSearchResult candidate, boolean accepted,
            String reason, Set<String> matchedTopicIds) { }
}
