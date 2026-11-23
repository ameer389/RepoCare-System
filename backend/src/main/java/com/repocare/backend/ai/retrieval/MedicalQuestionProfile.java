package com.repocare.backend.ai.retrieval;

import com.repocare.backend.ai.chat.ChatBiomarkerLexicon;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** Bounded, deterministic vocabulary for the report panels supported by RepoCare v1. */
final class MedicalQuestionProfile {

    enum Intent { DEFINITION, INTERPRETATION, PREPARATION, SPECIMEN, REFERENCE, GENERAL }

    // Question purpose is separate from personal-source authorization and Mayo evidence intent.
    enum Purpose { STORED_FACT, EXPLANATION, INTERPRETATION, TEST_REQUIREMENTS, UNSPECIFIED, FULL_REPORT_SUMMARY }

    private static final Pattern FACT_REQUEST = Pattern.compile(
            "^(?:what (?:is|are|was|were|s)|show(?: me)?|list|give me|tell me|how much|how many)\\b.*"
                    + "\\b(?:results?|values?|levels?|readings?|scores?|flags?)\\b"
                    + "|^(?:is|are|was|were)\\b.*\\b(?:flagged|marked|recorded|stored|reported|listed)\\b");
    private static final Pattern EVIDENCE_REQUEST = Pattern.compile(
            "\\b(?:explain|explained|explanation|mean|means|meaning|why|interpret|interpretation|indicate|indicates"
                    + "|significance|dangerous|serious|concerned|difference|compare|compared|should i"
                    + "|tell me about|reference|guidelines?|requirements?|required|performed|collected|collection)\\b"
                    + "|وش يعني|ماذا يعني|ما معنى|يدل على");
    private static final Pattern PREPARATION_ACTION = Pattern.compile(
            "\\b(?:need|must|should|required?|requirements?|before|prepare|preparation|avoid|empty stomach)\\b"
                    + "|\\bhow (?:long|many hours)\\b"
                    + "|(?:اصوم|أصوم|صيام|على الريق|قبل التحليل|استعد|تحضير)");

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

    // Mayo-only concepts not represented by a stored canonical biomarker.
    private static final List<Topic> TOPICS = List.of(
            topic("BILIRUBIN", "bilirubin", "بيليروبين", "البيليروبين"),
            topic("CREATININE_CLEARANCE", "creatinine clearance", "creatinine clear", "تصفية الكرياتينين"));
    private static final Pattern ARABIC_FACT = Pattern.compile("^(?:كم|وش نتيجة|ما نتيجة|وش نسبة|عطني|اعطني)\\b|^(?:وش|ايش) .*(?:المسجل|المسجلة)");
    private static final Pattern EXPLICIT_EXPLANATION = Pattern.compile(
            "\\b(?:explain|explained|interpret|why|mean|means|meaning|indicate|indicates|concerned|dangerous|serious|different)\\b"
                    + "|\\bwhat counts as\\b"
                    + "|(?:وش يعني|وش معني|ما معني|معني|معناها|معناه|وظيفة|فائدة|دلالة|اشرح|فسر|ليش|ليه|لماذا|تفسير|يدل)");
    private static final Pattern PROFILE_FIELDS = Pattern.compile(
            "\\b(?:profile|weight|height|age)\\b|(?:وزني|طولي|عمري|ملفي الصحي)");
    private static final Pattern SUMMARY_FIELDS = Pattern.compile(
            "\\b(?:(?:heart )?health score|health status|my score|health summary|overall summary|overall health status)\\b"
                    + "|درجتي الصحي[ةه]|نتيجتي الصحي[ةه]|حالتي الصحي[ةه]|ملخصي الصحي|وضعي الصحي|سكوري|الهيلث سكور");

    private final String normalized;
    private final Set<String> topicIds;
    private final Intent intent;
    private final boolean personal;
    private final String specimen;
    private final String broadMedicalTopic;
    private final boolean comparison;
    private final Set<String> canonicalCodes;
    private final boolean identityAmbiguous;
    private final boolean reportSummary;

    private MedicalQuestionProfile(String normalized, Set<String> topicIds, Intent intent,
            boolean personal, String specimen, String broadMedicalTopic, boolean comparison, Set<String> canonicalCodes,
            boolean identityAmbiguous, boolean reportSummary) {
        this.normalized = normalized;
        this.topicIds = java.util.Collections.unmodifiableSet(new LinkedHashSet<>(topicIds));
        this.intent = intent;
        this.personal = personal;
        this.specimen = specimen;
        this.broadMedicalTopic = broadMedicalTopic;
        this.comparison = comparison;
        this.canonicalCodes = java.util.Collections.unmodifiableSet(new LinkedHashSet<>(canonicalCodes));
        this.identityAmbiguous = identityAmbiguous;
        this.reportSummary = reportSummary;
    }

    static MedicalQuestionProfile analyze(String question) {
        String normalized = ChatBiomarkerLexicon.normalize(question);
        var identities = ChatBiomarkerLexicon.match(question);
        Set<String> topics = new LinkedHashSet<>();
        identities.codes().stream().map(MedicalQuestionProfile::retrievalIdentity).forEach(topics::add);
        for (Topic topic : TOPICS) if (topic.matches(normalized)) topics.add(topic.id());
        if (topics.contains("CREATININE_CLEARANCE")) topics.remove("CREATININE");
        if (topics.contains("BILIRUBIN_DIRECT") || topics.contains("BILIRUBIN_TOTAL") || topics.contains("BILIRUBIN_INDIRECT")) topics.remove("BILIRUBIN");
        if (topics.contains("CHOLESTEROL_TOTAL") && !normalized.contains("total") && !normalized.contains("الكلي")
                && !normalized.contains("الاجمالي") && !normalized.contains("cholesterol total")) {
            topics.remove("CHOLESTEROL_TOTAL"); topics.add("CHOLESTEROL");
        }
        // Prefer the more explicit identity over its generic parent.
        if (topics.contains("BILIRUBIN_DIRECT") || topics.contains("BILIRUBIN_TOTAL")) topics.remove("BILIRUBIN");
        if (topics.contains("CHOLESTEROL_TOTAL")) topics.remove("CHOLESTEROL");
        if (topics.contains("GLUCOSE_FASTING") || topics.contains("GLUCOSE_RANDOM")) topics.remove("GLUCOSE");
        if (topics.contains("CREATININE_CLEARANCE")) topics.remove("CREATININE");
        if (topics.contains("BUN")) topics.remove("UREA");
        // A single "fasting glucose" subject does not by itself ask how to prepare.
        // Preserve existing multi-topic evidence intents and comparison selection.
        boolean preparation = PREPARATION.matcher(normalized).find()
                && (topics.size() != 1 || !topics.contains("GLUCOSE_FASTING")
                        || PREPARATION_ACTION.matcher(normalized).find());
        Intent intent = SPECIMEN.matcher(normalized).find() ? Intent.SPECIMEN
                : preparation ? Intent.PREPARATION
                : REFERENCE.matcher(normalized).find() ? Intent.REFERENCE
                : storedFactQuestion(normalized) && !EXPLICIT_EXPLANATION.matcher(normalized).find() ? Intent.GENERAL
                : normalized.matches(".*(?:اشرح|فسر|ليش|ليه|لماذا|وظيفة|معني).*") ? Intent.INTERPRETATION
                : INTERPRETATION.matcher(normalized).find() ? Intent.INTERPRETATION
                : DEFINITION.matcher(normalized).find() ? Intent.DEFINITION : Intent.GENERAL;
        boolean asksSpecimenChoice = containsAny(normalized, "blood or urine", "serum or urine",
                "دم أو بول", "دم او بول", "سيرم أو بول", "سيرم او بول");
        String specimen = asksSpecimenChoice ? null : containsAny(normalized, "urine", "بول") ? "URINE"
                : containsAny(normalized, "serum", "مصل", "سيرم") ? "SERUM"
                : containsAny(normalized, "plasma", "بلازما") ? "PLASMA"
                : containsAny(normalized, "blood", "دم") ? "BLOOD" : null;
        boolean comparison = normalized.matches(".*(?:\\bdifference\\b|\\bcompare\\b|الفرق|قارن).*") || topics.size() > 1;
        boolean personal = PERSONAL.matcher(normalized).find() || normalized.matches(".*(?:وزني|طولي|عمري|درجتي الصحية|حالتي الصحية|الهيلث سكور|جهازي|تنبيهات صحية|اخر قراءة|اخر تقرير).*")
                || SUMMARY_FIELDS.matcher(normalized).find()
                || (!identities.codes().isEmpty() && ARABIC_FACT.matcher(normalized).find());
        return new MedicalQuestionProfile(normalized, topics, intent, personal, specimen,
                null, comparison, identities.codes(), identities.ambiguous(), false);
    }

    static MedicalQuestionProfile fromValidated(String question, Set<String> canonicalBiomarkers, Intent intent,
            boolean personal, String broadMedicalTopic, boolean comparison) {
        return fromValidated(question, canonicalBiomarkers, intent, personal, broadMedicalTopic, comparison, false);
    }

    static MedicalQuestionProfile fromValidated(String question, Set<String> canonicalBiomarkers, Intent intent,
            boolean personal, String broadMedicalTopic, boolean comparison, boolean reportSummary) {
        Set<String> topics = new LinkedHashSet<>();
        canonicalBiomarkers.stream().map(MedicalQuestionProfile::retrievalIdentity).forEach(topics::add);
        String normalized = ChatBiomarkerLexicon.normalize(question);
        return new MedicalQuestionProfile(normalized, topics, intent, personal, null,
                blankToNull(broadMedicalTopic), comparison, canonicalBiomarkers, ChatBiomarkerLexicon.match(question).ambiguous(), reportSummary);
    }

    Set<String> canonicalBiomarkers() { return canonicalCodes; }
    boolean identityAmbiguous() { return identityAmbiguous; }
    String personalSource() {
        if (PROFILE_FIELDS.matcher(normalized).find()) return "PROFILE";
        if (SUMMARY_FIELDS.matcher(normalized).find()) return "HEALTH_SUMMARY";
        if (normalized.matches(".*(?:تنبيهات|تنبيه صحي).*")) return "HEALTH_ALERT";
        if (normalized.matches(".*(?:قراءة|قراءات).*")) return "SENSOR_READING";
        if (normalized.contains("جهاز")) return "DEVICE";
        return null;
    }
    boolean latestReportWording() { return normalized.contains("اخر تقرير") || normalized.contains("اخر تحليل") || normalized.contains("اخر فحص"); }
    boolean explanationRequested() { return EXPLICIT_EXPLANATION.matcher(normalized).find(); }

    boolean fullReportSummaryRequested() {
        return fullReportSummaryRequested(false);
    }

    // An attached report supplies the scope; an explicit explanation need not also say "entire".
    // Reuse the existing action/subject recognition, while keeping specific subjects out.
    boolean attachedReportSummaryRequested() {
        return topicIds.isEmpty() && personalSource() == null && !identityAmbiguous
                && purpose() != Purpose.TEST_REQUIREMENTS && fullReportSummaryRequested(true);
    }

    private boolean fullReportSummaryRequested(boolean attached) {
        if (normalized.matches(".*(?:\\b(?:not|dont|never)\\b|لا تلخص|لا تشرح|بدون تلخيص).*")) return false;
        return normalized.matches(".*(?:\\b(?:summarize|summarise)\\b|\\b(?:give|provide|show) me (?:a |the )?summary\\b|لخص|اعطني ملخص).*" )
                && normalized.matches(".*(?:\\breport\\b|تقرير|تقريري|تحليلي).*" )
                || normalized.matches(".*(?:\\b(?:explain|interpret)\\b|اشرح|فسر).*" )
                && (attached || normalized.matches(".*(?:\\b(?:full|whole|entire|complete)\\b|كامل|بالكامل|كله).*" ))
                && normalized.matches(".*(?:\\breport\\b|تقرير|تقريري|تحليلي).*" );
    }

    boolean explicitLatestReportSummary() {
        return fullReportSummaryRequested() && (latestReportWording()
                || normalized.matches(".*\\b(?:latest|last|most recent) (?:completed )?(?:medical |lab |blood )?report\\b.*")
                || normalized.contains("تقريري الاخير")
                || normalized.matches(".*(?:اخر تقرير|اخر تحليل)(?: طبي)?.*"));
    }

    boolean medical() { return !topicIds.isEmpty() || personalSource() != null || broadMedicalTopic != null || MEDICAL_WORDING.matcher(normalized).find(); }
    boolean personal() { return personal; }
    Intent intent() { return intent; }
    Purpose purpose() {
        if (reportSummary) return Purpose.FULL_REPORT_SUMMARY;
        if (intent == Intent.PREPARATION || intent == Intent.SPECIMEN || intent == Intent.REFERENCE) {
            return Purpose.TEST_REQUIREMENTS;
        }
        if (storedFactQuestion(normalized)) return Purpose.STORED_FACT;
        if (intent == Intent.INTERPRETATION) return Purpose.INTERPRETATION;
        if (intent == Intent.DEFINITION || EVIDENCE_REQUEST.matcher(normalized).find()) return Purpose.EXPLANATION;
        return Purpose.UNSPECIFIED;
    }

    private static boolean storedFactQuestion(String normalized) {
        return (FACT_REQUEST.matcher(normalized).find() || ARABIC_FACT.matcher(normalized).find())
                && !EVIDENCE_REQUEST.matcher(normalized).find() && !EXPLICIT_EXPLANATION.matcher(normalized).find();
    }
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
