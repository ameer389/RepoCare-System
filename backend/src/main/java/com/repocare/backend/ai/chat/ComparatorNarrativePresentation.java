package com.repocare.backend.ai.chat;

import com.repocare.backend.ai.response.ResponseContext;
import com.repocare.backend.ai.response.ResponseContext.Measurement;
import java.util.LinkedHashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Presentation repair for explicit labelled results and bounded sentence-level result grammar.
 * This is not a semantic validator: arbitrary paraphrases and indirect assertions are not recognized.
 * General prose and educational numbers outside this small grammar are left unchanged.
 */
final class ComparatorNarrativePresentation {
    private static final Pattern LABEL = Pattern.compile("^(?:[-*] |[0-9٠-٩]+[.)] )?\\*{0,2}([^:：\\n]+?)\\*{0,2}[:：]\\s*(.*)$");
    private static final String NUMBER = "[0-9٠-٩۰-۹]+(?:[.٫][0-9٠-٩۰-۹]+)?";
    private static final String COMPARATOR = "(?:[<>=≤≥]{1,2}|(?i:exactly|equal to|less than(?: or equal to)?|greater than(?: or equal to)?|at most|at least|below|above)|أقل من(?: أو يساوي)?|أكبر من(?: أو يساوي)?|يساوي)";
    private static final String FLAG = "(?i:HIGH|LOW|NORMAL|elevated)|مرتفع|منخفض|طبيعي";
    private static final Pattern EMBEDDED = Pattern.compile(
            "(?iu)^(?:(?:كوليسترول|نتيجة|تحليل|your|the|cholesterol)\\s+)?(.+?)\\s+"
            + "(?:بقيمة|بمقدار|بلغ|is|reached|has a value of|has a result of|was measured at)\\s+(.+?)[.!؟]?$",
            Pattern.UNICODE_CHARACTER_CLASS);
    private static final Pattern REFERENCE_INTRO = Pattern.compile(
            "(?iu)^(?:بناءً على المرجع (?:المخزن|المحفوظ)،\\s*|based on the stored reference,\\s*)");
    // Only a direct follow-on conclusion, with no second sentence or unrelated paragraph.
    private static final Pattern CONCLUSION = Pattern.compile(
            "(?iu)^(?:this (?:result|value) is (?:elevated|high|low|normal|above|below)"
            + "|هذه (?:القيمة|النتيجة) (?:أعلى|أقل|مرتفعة|منخفضة|طبيعية))[^.!?؟\\n]*[.!؟]?$"
            + "|^(?:" + FLAG + ")[.]?$");

    String render(String explanation, ResponseContext context, PreparedAnswerFormatter formatter) {
        // Bounded results without a stored flag: the backend result row states the value with its comparator and
        // "cannot be classified from this result" exactly once, so a restated narrative line is dropped, not repeated.
        Map<Measurement, String> uncertainty = new LinkedHashMap<>();
        context.measurements().stream().filter(BoundedResultUncertainty::indeterminate)
                .forEach(m -> uncertainty.put(m, ""));
        Set<Measurement> emitted = new HashSet<>();
        String[] lines = (explanation == null ? "" : explanation).split("\\n", -1);
        Measurement preceding = null;
        for (int i = 0; i < lines.length; i++) {
            lines[i] = embeddedSentences(lines[i], context, formatter, uncertainty, emitted);
            String line = lines[i].strip();
            if (preceding != null && CONCLUSION.matcher(line).matches()) {
                // The replacement result already includes the actual stored flag (including null).
                lines[i] = uncertainty.containsKey(preceding) ? "" : formatter.choose(context,
                        "التصنيف هو التصنيف المحفوظ المبين أعلاه؛ لا نستنتج تصنيفًا إضافيًا من حد القياس.",
                        "The classification is the stored classification shown above; no additional classification is inferred from the measurement bound.");
                preceding = null;
                continue;
            }
            preceding = null;
            var label = LABEL.matcher(line);
            if (!label.matches()) continue;
            String code = ChatBiomarkerLexicon.exactLabelCode(label.group(1));
            var matches = context.measurements().stream().filter(m -> m.canonicalCode().equals(code)).toList();
            if (matches.size() != 1) continue; // Do not guess between repeated measurements.
            var m = matches.get(0);
            String unit = m.unit() == null ? "" : Pattern.quote(m.unit());
            String result = "^(?:" + COMPARATOR + "\\s*)?" + NUMBER + "\\s*" + unit
                    + "(?:\\s+(?i:or less|or higher|or more))?[.]?(?:\\s+(?:" + FLAG + ")[.]?)?$";
            if (!Pattern.compile(result).matcher(label.group(2).strip()).matches()) continue;
            lines[i] = replacement(context, m, formatter, uncertainty, emitted);
            preceding = m;
        }
        return String.join("\n", lines).strip().replaceAll("\\n{3,}", "\n\n");
    }

    private String embeddedSentences(String line, ResponseContext context, PreparedAnswerFormatter formatter,
            Map<Measurement, String> uncertainty, Set<Measurement> emitted) {
        // Split only at sentence punctuation followed by whitespace/end: decimal points remain intact.
        // No substitutions run over arbitrary numbers or across paragraph boundaries.
        String[] sentences = line.split("(?<=[.!?؟])(?=\\s|$)", -1);
        Measurement preceding = null;
        for (int i = 0; i < sentences.length; i++) {
            String sentence = sentences[i].strip();
            String leading = sentences[i].substring(0, sentences[i].length() - sentences[i].stripLeading().length());
            String conclusion = REFERENCE_INTRO.matcher(sentence).replaceFirst("");
            if (preceding != null && CONCLUSION.matcher(conclusion).matches()) {
                // The preceding replacement includes the authoritative reference and stored flag.
                sentences[i] = uncertainty.containsKey(preceding) ? "" : leading + formatter.choose(context,
                        "لا نستنتج مقارنة إضافية بالمرجع أو تصنيفًا غير محفوظ من هذا القياس.",
                        "No additional reference comparison or unstored classification is inferred from this measurement.");
                preceding = null;
                continue;
            }
            preceding = null;
            var embedded = EMBEDDED.matcher(sentence);
            if (!embedded.matches()) continue;
            String code = presentationCode(embedded.group(1));
            var matches = context.measurements().stream().filter(m -> m.canonicalCode().equals(code)).toList();
            if (matches.size() != 1) continue;
            var m = matches.get(0);
            if (uncertainty.containsKey(m)
                    && Pattern.compile("^(?:" + COMPARATOR + "\\s*)?" + NUMBER + "(?=\\s|$)").matcher(embedded.group(2)).find()) {
                // This is an explicit named result sentence. Replace its attached clauses as a unit,
                // never numbers inside it. Do not discard a clause naming a different biomarker.
                var others = ChatBiomarkerLexicon.match(embedded.group(2));
                if (others.ambiguous() || others.codes().stream().anyMatch(other -> !other.equals(m.canonicalCode()))) continue;
                sentences[i] = leading + replacement(context, m, formatter, uncertainty, emitted);
                preceding = m;
                continue;
            }
            String unit = m.unit() == null ? "" : Pattern.quote(m.unit());
            if (!Pattern.matches("(?:" + COMPARATOR + "\\s*)?" + NUMBER + "\\s*" + unit
                    + "(?:\\s+(?i:or less|or higher|or more))?", embedded.group(2))) continue;
            sentences[i] = leading + replacement(context, m, formatter, uncertainty, emitted);
            preceding = m;
        }
        return String.join("", sentences);
    }

    private String replacement(ResponseContext c, Measurement m, PreparedAnswerFormatter formatter,
            Map<Measurement, String> uncertainty, Set<Measurement> emitted) {
        if (uncertainty.containsKey(m)) { emitted.add(m); return ""; }
        return "- " + formatter.measurement(c, m);
    }

    private String presentationCode(String label) {
        String code = ChatBiomarkerLexicon.exactLabelCode(label);
        if (code != null) return code;
        // Mixed Arabic/Latin label spelling; resolution still requires an existing exact alias.
        String mixed = label.replaceFirst("^الكوليسترول\\s+", "")
                .replaceFirst("^غير[-\\s]+(?=[A-Za-z])", "Non-");
        return ChatBiomarkerLexicon.exactLabelCode(mixed);
    }
}
