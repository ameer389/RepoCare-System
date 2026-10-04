package com.repocare.backend.ai.retrieval;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** Bounded, deterministic vocabulary for the report panels supported by RepoCare v1. */
final class MedicalQuestionProfile {

    enum Intent { DEFINITION, INTERPRETATION, PREPARATION, SPECIMEN, REFERENCE, GENERAL }

    private static final Pattern PERSONAL = Pattern.compile(
            "\\b(?:my|mine|my result|my results|my value|my values|latest result|latest results)\\b"
                    + "|(?:عندي|نتيجتي|نتائجي|تحليلي|تحاليلِي|حقي)", Pattern.CASE_INSENSITIVE);
    private static final Pattern DEFINITION = Pattern.compile(
            "\\bwhat (?:is|are|does)\\b|\\bmean\\b|\\bdifference\\b|(?:وش|ما|ايش|إيش)\\s+(?:هو|هي|يعني)?|ما معنى|الفرق",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern INTERPRETATION = Pattern.compile(
            "\\b(?:high|low|elevated|increase|decrease|indicate|interpret|significance|dangerous|serious)\\b"
                    + "|(?:ارتفاع|مرتفع|عالي|انخفاض|منخفض|واطي|يدل|يعني|تفسير|خطير)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern PREPARATION = Pattern.compile(
            "\\b(?:fast|fasting|prepare|preparation|empty stomach|avoid food|avoid eating)\\b"
                    + "|(?:اصوم|أصوم|صيام|صايم|صائم|على الريق|قبل التحليل|استعد|تحضير)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern SPECIMEN = Pattern.compile(
            "\\b(?:specimen|sample|blood or urine|serum or urine|collection type)\\b"
                    + "|(?:عينة|نوع العينة|دم أو بول|دم او بول|سيرم أو بول|سيرم او بول)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern REFERENCE = Pattern.compile(
            "\\b(?:reference (?:value|values|range|ranges)|normal (?:value|values|range|ranges))\\b"
                    + "|(?:القيم المرجعية|المدى الطبيعي|النسبة الطبيعية|القيمة الطبيعية)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern MEDICAL_WORDING = Pattern.compile(
            "\\b(?:health|medical|lab|labs|laboratory|blood|serum|plasma|urine|biomarker|kidney|renal|liver)\\b"
                    + "|(?:صحة|طبي|مختبر|تحليل|تحاليل|فحص|فحوصات|دم|مصل|سيرم|بول|نتيجة|نتائج)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern FOLLOW_UP_REFERENCE = Pattern.compile(
            "^(?:and|but|okay|ok|then)\\b|\\b(?:what about|how about|the previous|the one before|that result"
                    + "|that value|what if it|if it is|if that is)\\b",
            Pattern.CASE_INSENSITIVE);

    private static final List<Topic> TOPICS = List.of(
            topic("ALT", "alt", "alanine aminotransferase", "sgpt"),
            topic("AST", "ast", "aspartate aminotransferase", "sgot"),
            topic("HEMOGLOBIN", "hemoglobin", "haemoglobin", "hgb", "hb", "هيموجلوبين", "الهيموجلوبين"),
            topic("RDW_CV", "rdw-cv", "rdw cv", "red cell distribution width"),
            topic("RDW_SD", "rdw-sd", "rdw sd", "rdw_sd", "red cell distribution width standard deviation"),
            topic("ANC", "absolute neutrophil count", "anc", "neutrophil absolute"),
            topic("WBC", "white blood cell", "white blood cells", "wbc", "كريات الدم البيضاء"),
            topic("RBC", "red blood cell", "red blood cells", "rbc", "كريات الدم الحمراء"),
            topic("PLATELETS", "platelet", "platelets", "plt", "صفائح", "الصفائح"),
            topic("BILIRUBIN_DIRECT", "direct bilirubin", "conjugated bilirubin", "البيليروبين المباشر"),
            topic("BILIRUBIN_TOTAL", "total bilirubin", "bilirubin total", "البيليروبين الكلي"),
            topic("BILIRUBIN", "bilirubin", "بيليروبين", "البيليروبين"),
            topic("ALP", "alkaline phosphatase", "alp"),
            topic("ALBUMIN", "albumin", "الألبومين", "البومين"),
            topic("CREATININE_CLEARANCE", "creatinine clearance", "creatinine clear", "تصفية الكرياتينين"),
            topic("CREATININE", "creatinine", "كرياتينين", "الكرياتينين"),
            topic("EGFR", "egfr", "estimated glomerular filtration rate"),
            topic("BUN", "bun", "blood urea nitrogen"),
            topic("UREA", "urea", "bun", "blood urea nitrogen", "يوريا"),
            topic("LDL", "ldl", "low-density lipoprotein", "low density lipoprotein", "الكوليسترول الضار"),
            topic("HDL", "hdl", "high-density lipoprotein", "high density lipoprotein", "الكوليسترول النافع"),
            topic("TRIGLYCERIDES", "triglyceride", "triglycerides", "دهون ثلاثية", "الدهون الثلاثية"),
            topic("CHOLESTEROL_TOTAL", "total cholesterol", "cholesterol total", "الكوليسترول الكلي"),
            topic("CHOLESTEROL", "cholesterol", "كوليسترول", "الكوليسترول"),
            topic("GLUCOSE_FASTING", "fasting glucose", "fasting blood sugar", "سكر صايم", "السكر الصايم"),
            topic("GLUCOSE_RANDOM", "random glucose", "random blood sugar", "سكر عشوائي", "السكر العشوائي"),
            topic("HBA1C", "hba1c", "a1c", "glycated hemoglobin", "السكر التراكمي"),
            topic("GLUCOSE", "glucose", "blood sugar", "سكر الدم", "السكر"));

    private final String normalized;
    private final Set<String> topicIds;
    private final Intent intent;
    private final boolean personal;
    private final String specimen;
    private final String broadMedicalTopic;
    private final boolean comparison;

    private MedicalQuestionProfile(String normalized, Set<String> topicIds, Intent intent,
            boolean personal, String specimen, String broadMedicalTopic, boolean comparison) {
        this.normalized = normalized;
        this.topicIds = java.util.Collections.unmodifiableSet(new LinkedHashSet<>(topicIds));
        this.intent = intent;
        this.personal = personal;
        this.specimen = specimen;
        this.broadMedicalTopic = broadMedicalTopic;
        this.comparison = comparison;
    }

    static MedicalQuestionProfile analyze(String question) {
        String normalized = question == null ? "" : question.toLowerCase(Locale.ROOT)
                .replaceAll("[\\u2010\\u2011\\u2012\\u2013\\u2014\\u2212]", "-")
                .replaceAll("[\\p{Punct}&&[^-]]+", " ").replaceAll("\\s+", " ").strip();
        Set<String> topics = new LinkedHashSet<>();
        for (Topic topic : TOPICS) if (topic.matches(normalized)) topics.add(topic.id());
        // Prefer the more explicit identity over its generic parent.
        if (topics.contains("BILIRUBIN_DIRECT") || topics.contains("BILIRUBIN_TOTAL")) topics.remove("BILIRUBIN");
        if (topics.contains("CHOLESTEROL_TOTAL")) topics.remove("CHOLESTEROL");
        if (topics.contains("GLUCOSE_FASTING") || topics.contains("GLUCOSE_RANDOM")) topics.remove("GLUCOSE");
        if (topics.contains("CREATININE_CLEARANCE")) topics.remove("CREATININE");
        if (topics.contains("BUN")) topics.remove("UREA");
        Intent intent = SPECIMEN.matcher(normalized).find() ? Intent.SPECIMEN
                : PREPARATION.matcher(normalized).find() ? Intent.PREPARATION
                : REFERENCE.matcher(normalized).find() ? Intent.REFERENCE
                : INTERPRETATION.matcher(normalized).find() ? Intent.INTERPRETATION
                : DEFINITION.matcher(normalized).find() ? Intent.DEFINITION : Intent.GENERAL;
        boolean asksSpecimenChoice = containsAny(normalized, "blood or urine", "serum or urine",
                "دم أو بول", "دم او بول", "سيرم أو بول", "سيرم او بول");
        String specimen = asksSpecimenChoice ? null : containsAny(normalized, "urine", "بول") ? "URINE"
                : containsAny(normalized, "serum", "مصل", "سيرم") ? "SERUM"
                : containsAny(normalized, "plasma", "بلازما") ? "PLASMA"
                : containsAny(normalized, "blood", "دم") ? "BLOOD" : null;
        boolean comparison = normalized.matches(".*(?:\\bdifference\\b|\\bcompare\\b|ط§ظ„ظپط±ظ‚|ظ‚ط§ط±ظ†).*")
                || topics.size() > 1;
        return new MedicalQuestionProfile(normalized, topics, intent, PERSONAL.matcher(normalized).find(), specimen,
                null, comparison);
    }

    static MedicalQuestionProfile fromValidated(String question, Set<String> canonicalBiomarkers, Intent intent,
            boolean personal, String broadMedicalTopic, boolean comparison) {
        Set<String> topics = new LinkedHashSet<>();
        canonicalBiomarkers.stream().map(MedicalQuestionProfile::retrievalIdentity).forEach(topics::add);
        String normalized = question == null ? "" : question.toLowerCase(Locale.ROOT)
                .replaceAll("[\\u2010\\u2011\\u2012\\u2013\\u2014\\u2212]", "-")
                .replaceAll("[\\p{Punct}&&[^-]]+", " ").replaceAll("\\s+", " ").strip();
        return new MedicalQuestionProfile(normalized, topics, intent, personal, null,
                blankToNull(broadMedicalTopic), comparison);
    }

    boolean medical() { return !topicIds.isEmpty() || broadMedicalTopic != null || MEDICAL_WORDING.matcher(normalized).find(); }
    boolean personal() { return personal; }
    Intent intent() { return intent; }
    String specimen() { return specimen; }
    Set<String> topicIds() { return topicIds; }
    boolean comparison() { return comparison; }
    boolean refersToPreviousContext() { return FOLLOW_UP_REFERENCE.matcher(normalized).find(); }

    boolean materiallyAmbiguous() {
        return topicIds.contains("CREATININE") && specimen == null
                && (intent == Intent.INTERPRETATION || intent == Intent.REFERENCE);
    }

    String genericEmbeddingQuery() {
        return genericEmbeddingQuery(topicIds, comparison);
    }

    // Retrieval phrasing only: retain the original profile for evidence selection and classification.
    String genericEmbeddingQueryForTopic(String topic) {
        if (!topicIds.contains(topic)) throw new IllegalArgumentException("Topic is outside the validated profile.");
        return genericEmbeddingQuery(Set.of(topic), false);
    }

    private String genericEmbeddingQuery(Set<String> queryTopics, boolean queryComparison) {
        List<String> parts = new ArrayList<>();
        for (String id : queryTopics) parts.add(display(id));
        if (broadMedicalTopic != null && parts.stream().noneMatch(broadMedicalTopic::equalsIgnoreCase)) {
            parts.add(broadMedicalTopic);
        }
        if (specimen != null && parts.stream().noneMatch(p -> p.equalsIgnoreCase(specimen))) {
            parts.add(0, specimen.toLowerCase(Locale.ROOT));
        }
        String intentPhrase = switch (intent) {
            case DEFINITION -> "definition";
            case INTERPRETATION -> "clinical interpretation";
            case PREPARATION -> "patient preparation fasting requirements";
            case SPECIMEN -> "specimen requirements";
            case REFERENCE -> "reference values";
            case GENERAL -> "laboratory test information";
        };
        if (!String.join(" ", parts).contains(intentPhrase)) parts.add(intentPhrase);
        if (queryComparison) parts.add("comparison");
        return String.join(" ", parts);
    }

    private static String retrievalIdentity(String canonical) {
        return switch (canonical) {
            case "HGB" -> "HEMOGLOBIN";
            case "PLT" -> "PLATELETS";
            case "NEUT_ABS" -> "ANC";
            case "HDL_C" -> "HDL";
            case "LDL_C" -> "LDL";
            case "TOTAL_CHOLESTEROL" -> "CHOLESTEROL_TOTAL";
            case "GLUCOSE_UNSPECIFIED" -> "GLUCOSE";
            default -> canonical;
        };
    }

    static String canonicalIdentity(String retrievalIdentity) {
        return switch (retrievalIdentity) {
            case "HEMOGLOBIN" -> "HGB";
            case "PLATELETS" -> "PLT";
            case "ANC" -> "NEUT_ABS";
            case "HDL" -> "HDL_C";
            case "LDL" -> "LDL_C";
            case "CHOLESTEROL_TOTAL" -> "TOTAL_CHOLESTEROL";
            case "CHOLESTEROL" -> "TOTAL_CHOLESTEROL";
            case "GLUCOSE" -> "GLUCOSE_UNSPECIFIED";
            default -> retrievalIdentity;
        };
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    private static String display(String id) {
        return switch (id) {
            case "NON_HDL_C" -> "non-HDL cholesterol";
            case "RDW_CV" -> "RDW-CV";
            case "RDW_SD" -> "RDW-SD";
            case "ANC" -> "absolute neutrophil count";
            case "BILIRUBIN_DIRECT" -> "direct bilirubin";
            case "BILIRUBIN_TOTAL" -> "total bilirubin";
            case "CREATININE_CLEARANCE" -> "creatinine clearance";
            case "CHOLESTEROL_TOTAL" -> "total cholesterol";
            case "GLUCOSE_FASTING" -> "fasting glucose";
            case "GLUCOSE_RANDOM" -> "random glucose";
            default -> id.toLowerCase(Locale.ROOT).replace('_', ' ');
        };
    }

    private static Topic topic(String id, String... aliases) { return new Topic(id, List.of(aliases)); }

    private static boolean containsAny(String text, String... values) {
        for (String value : values) if (text.contains(value)) return true;
        return false;
    }

    private record Topic(String id, List<String> aliases) {
        boolean matches(String text) {
            for (String alias : aliases) {
                if (Pattern.compile("(?<![\\p{L}\\p{N}])" + Pattern.quote(alias)
                        + "(?![\\p{L}\\p{N}])", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE)
                        .matcher(text).find()) return true;
            }
            return false;
        }
    }
}
