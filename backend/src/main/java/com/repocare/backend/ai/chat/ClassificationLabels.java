package com.repocare.backend.ai.chat;

import com.repocare.backend.ai.response.ResponseContext.AnswerLanguage;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Localized classification words for prepared provider JSON ({@code classificationLabel}) and a deterministic
 * clean-up of internal enum tokens in generated prose. The clean-up is a fixed substitution, never a repair or
 * regenerate call: a standalone upper-case token such as HIGH, LOW, NORMAL, INDETERMINATE, STORED_FACT or
 * FULL_REPORT_SUMMARY becomes its label in the answer language. Biomarker abbreviations (HDL, LDL, MCH, ALT…) and
 * units are never in the token table, and a token joined to other Latin letters, digits, "_" or "-" is left alone.
 */
public final class ClassificationLabels {
    private ClassificationLabels() { }

    /** Label for a provider-JSON classification (HIGH, LOW, NORMAL, INDETERMINATE); null for anything else. */
    public static String label(String classification, AnswerLanguage language) {
        if (classification == null) return null;
        String[] pair = MEASUREMENT_TOKENS.get(classification);
        if (pair == null || !CLASSIFICATIONS.contains(classification)) return null;
        return language == AnswerLanguage.AR ? pair[0] : pair[1];
    }

    private static final java.util.Set<String> CLASSIFICATIONS = java.util.Set.of("HIGH", "LOW", "NORMAL", "INDETERMINATE");

    /** Token → {Arabic, English}. Prepared (report and result) answers. */
    private static final Map<String, String[]> MEASUREMENT_TOKENS = new LinkedHashMap<>();
    /** Extra tokens of the band-reading projection (typicalRange); source explanations only. */
    private static final Map<String, String[]> BAND_TOKENS = new LinkedHashMap<>();
    static {
        MEASUREMENT_TOKENS.put("HIGH", new String[] {"مرتفع", "high"});
        MEASUREMENT_TOKENS.put("LOW", new String[] {"منخفض", "low"});
        MEASUREMENT_TOKENS.put("NORMAL", new String[] {"ضمن المرجع", "within the reference range"});
        MEASUREMENT_TOKENS.put("INDETERMINATE", new String[] {"لا يمكن تصنيفها من هذه النتيجة", "cannot be classified from this result"});
        MEASUREMENT_TOKENS.put("STORED_FACT", new String[] {"النتيجة المسجلة في تقريرك", "the result in your report"});
        MEASUREMENT_TOKENS.put("PERSONAL_INTERPRETATION", new String[] {"شرح نتيجتك", "the explanation of your result"});
        MEASUREMENT_TOKENS.put("MULTI_RESULT_REQUEST", new String[] {"نتائجك", "your results"});
        MEASUREMENT_TOKENS.put("FULL_REPORT_SUMMARY", new String[] {"ملخص التقرير", "the report summary"});
        MEASUREMENT_TOKENS.put("GENERAL_EXPLANATION", new String[] {"شرح عام", "a general explanation"});
        MEASUREMENT_TOKENS.put("GENERAL_KNOWLEDGE", new String[] {"معلومات عامة", "general information"});
        MEASUREMENT_TOKENS.put("MISSING_VALUE", new String[] {"غير متوفرة في هذا التقرير", "not available in this report"});
        MEASUREMENT_TOKENS.put("COMPARATOR_UNAVAILABLE", new String[] {"لا يمكن عرضها بدقة", "cannot be stated accurately"});
        MEASUREMENT_TOKENS.put("storedFlag", new String[] {"التصنيف", "classification"});
        MEASUREMENT_TOKENS.put("classificationLabel", new String[] {"التصنيف", "classification"});
        BAND_TOKENS.put("WITHIN", new String[] {"ضمن المعدل المعتاد", "within the usual range"});
        BAND_TOKENS.put("BELOW", new String[] {"أقل من المعدل المعتاد", "below the usual range"});
        BAND_TOKENS.put("ABOVE", new String[] {"أعلى من المعدل المعتاد", "above the usual range"});
        BAND_TOKENS.put("NOT_CLASSIFIED", new String[] {"غير مصنفة", "not classified"});
    }

    // A whole token only: not joined to Latin letters, digits, "_" or "-" (HIGH-sensitivity, LOWER, HIGH_RISK stay).
    private static final String BEFORE = "(?<![A-Za-z0-9_\\-])";
    private static final String AFTER = "(?![A-Za-z0-9_\\-])";
    private static final Pattern MEASUREMENT = tokens(MEASUREMENT_TOKENS.keySet());
    private static final Pattern WITH_BAND = tokens(concat());
    // "مسجل كـ LOW" / "كـLOW": the Arabic "as" prefix reads naturally as "على أنه".
    private static final Pattern ARABIC_AS = Pattern.compile("(?<!\\p{L})كـ*\\s*" + BEFORE + "(" + alternatives(concat()) + ")" + AFTER);

    /** Prepared answers (report summaries, results, general explanations). */
    public static String localize(String text, AnswerLanguage language) {
        return replace(text, language, MEASUREMENT, MEASUREMENT_TOKENS);
    }

    /** Source explanations (band readings and the other projections): also the typicalRange tokens. */
    public static String localizeSource(String text, AnswerLanguage language) {
        Map<String, String[]> all = new LinkedHashMap<>(MEASUREMENT_TOKENS);
        all.putAll(BAND_TOKENS);
        return replace(text, language, WITH_BAND, all);
    }

    /** Number of internal tokens a text holds (for a count-only log line). */
    public static int count(String text, boolean source) {
        if (text == null) return 0;
        var matcher = (source ? WITH_BAND : MEASUREMENT).matcher(text);
        int n = 0;
        while (matcher.find()) n++;
        return n;
    }

    private static String replace(String text, AnswerLanguage language, Pattern pattern, Map<String, String[]> table) {
        if (text == null || text.isEmpty()) return text;
        boolean arabic = language == AnswerLanguage.AR;
        String result = text;
        if (arabic) {
            var as = ARABIC_AS.matcher(result);
            StringBuilder out = new StringBuilder();
            while (as.find()) {
                String[] pair = table.get(as.group(1));
                as.appendReplacement(out, Matcher.quoteReplacement(pair == null ? as.group() : "على أنه " + pair[0]));
            }
            result = as.appendTail(out).toString();
        }
        var matcher = pattern.matcher(result);
        StringBuilder out = new StringBuilder();
        while (matcher.find()) {
            String[] pair = table.get(matcher.group(1));
            matcher.appendReplacement(out, Matcher.quoteReplacement(pair == null ? matcher.group() : arabic ? pair[0] : pair[1]));
        }
        return matcher.appendTail(out).toString();
    }

    private static java.util.Set<String> concat() {
        var all = new java.util.LinkedHashSet<>(MEASUREMENT_TOKENS.keySet());
        all.addAll(BAND_TOKENS.keySet());
        return all;
    }

    private static String alternatives(java.util.Set<String> tokens) {
        // Longest first, so NOT_CLASSIFIED is never read as a shorter token.
        return String.join("|", tokens.stream().sorted((a, b) -> b.length() - a.length()).map(Pattern::quote).toList());
    }

    private static Pattern tokens(java.util.Set<String> tokens) {
        return Pattern.compile(BEFORE + "(" + alternatives(tokens) + ")" + AFTER);
    }
}
