package com.repocare.backend.ai.chat;

import com.repocare.backend.ai.response.ResponseContext;
import com.repocare.backend.ai.response.ResponseContext.*;
import java.math.BigDecimal;
import java.util.ArrayList;

/** Natural explanation accompanies complete backend-authoritative results. */
public final class PreparedAnswerFormatter {
    public boolean arabic(ResponseContext c) { return c.language().answerLanguage() == AnswerLanguage.AR; }
    public String choose(ResponseContext c, String ar, String en) { return arabic(c) ? ar : en; }
    public String clarification(ResponseContext c) { return choose(c, "أي نتيجة أو موضوع صحي تقصد؟", AiChatSafetyPolicy.CLARIFICATION); }
    public String referenceUnavailable(ResponseContext c) {
        return choose(c, "لا تتوفر معلومات مرجعية معتمدة كافية لشرح الدلالة الطبية لهذه النتائج.",
                AiChatSafetyPolicy.REFERENCE_UNAVAILABLE);
    }
    public String limitation(ResponseContext c) {
        if (c.purpose() == Purpose.CLARIFICATION) return clarification(c);
        if ("KNOWN_IDENTITY_OVERLAPS_MEDICAL_MEANING".equals(c.coverage().limitationReason()))
            return choose(c, "تعذر تجهيز السؤال مع الحفاظ على الخصوصية والمعنى الطبي. أعد صياغته دون معلومات تعريفية.",
                    "I could not prepare this question while preserving privacy and medical meaning. Please rephrase it without identifying information.");
        if (c.purpose() == Purpose.FULL_REPORT_SUMMARY)
            return choose(c, "لا أستطيع تقديم ملخص كامل ودقيق لهذا التقرير ضمن الحدود الحالية. اسأل عن مجموعة محددة من النتائج أو تحليل بعينه.",
                    "I cannot provide a complete, accurate summary of this report within the current limits. Please ask about a specific panel or result.");
        if ("ROW_LIMIT_EXCEEDED".equals(c.coverage().limitationReason()) || "UTF8_LIMIT_EXCEEDED".equals(c.coverage().limitationReason()))
            return choose(c, "لا يمكن تغطية جميع النتائج المطلوبة ضمن الحدود الحالية. اسأل عن نتائج أقل.",
                    "All requested results cannot be covered within the current limits. Please ask about fewer results.");
        if (!c.measurements().isEmpty()) {
            if (!"REQUESTED_MEASUREMENT_UNAVAILABLE".equals(c.coverage().limitationReason()))
                return facts(c) + "\n" + choose(c, "تعذر عرض بعض البيانات المحفوظة بدقة.", "Some stored data could not be represented accurately.");
            var included = c.measurements().stream().map(Measurement::canonicalCode).toList();
            String missing = String.join(", ", c.question().canonicalCodes().stream().filter(code -> !included.contains(code)).toList());
            return facts(c) + "\n" + choose(c, "النتائج المطلوبة غير المتاحة في التقرير المحدد: ",
                    "Requested results unavailable in the selected report: ") + missing + ".";
        }
        return choose(c, "النتيجة المطلوبة غير متاحة في المصدر المحدد.", "The requested result is unavailable in the selected source.");
    }
    public String medicalFallback(ResponseContext c) {
        return choose(c, "يمكنني تقديم معلومات صحية عامة، لكن لا يمكنني تشخيص الحالات أو وصف العلاج أو التوصية بتغييرات في الأدوية أو جرعات الإنسولين. استشر مختصًا صحيًا مؤهلًا لاتخاذ قرارات تخص حالتك.",
                AiChatSafetyPolicy.MEDICAL_FALLBACK);
    }

    public String numericFallback(ResponseContext c) {
        if (c.purpose() == Purpose.FULL_REPORT_SUMMARY) return choose(c,
                "تعذر التحقق من الملخص المولد. أعرض النتائج المحفوظة فقط، دون تفسير طبي شامل.",
                "The generated overview could not be verified. Only stored results are shown, without a complete clinical interpretation.")
                + "\n\n" + reportDetails(c);
        return facts(c) + "\n" + choose(c,
                "أعرض الحقائق المحفوظة فقط؛ لم أعتمد تفسيرًا شخصيًا مولدًا.",
                "Only verified stored facts are shown; a generated personal interpretation has not been verified.");
    }

    public String validatedPersonalAnswer(ResponseContext c, java.util.List<String> educationQuotes, String explanation) {
        String narrative = new ComparatorNarrativePresentation().render(explanation, c, this);
        String answer = personalFindings(c);
        if (!narrative.isBlank()) answer = narrative + "\n\n" + answer;
        for (String quote : educationQuotes) answer += "\n\n" + choose(c,
                "للتوضيح العام، تذكر مختبرات مايو كلينك: «", "For general reference, Mayo Clinic Laboratories states: “")
                + quote + choose(c, "»", "”");
        return answer;
    }

    public String personalFindings(ResponseContext c) {
        return c.purpose() == Purpose.FULL_REPORT_SUMMARY ? reportDetails(c) : facts(c);
    }

    String uncertainty(ResponseContext c, Measurement m) {
        String name = m.displayName() == null || m.displayName().isBlank() ? m.canonicalCode() : m.displayName();
        String result = comparison(c, m.valueComparator()) + number(m.value()) + unit(m.unit());
        String reference = "RANGE".equals(m.referenceRule())
                ? number(m.referenceMin()) + "–" + number(m.referenceMax()) + unit(m.unit())
                : comparison(c, m.referenceRule()) + number(
                        m.referenceMin() == null ? m.referenceMax() : m.referenceMin()) + unit(m.unit());
        return choose(c,
                "نتيجة " + name + " مسجلة في المختبر على أنها " + result
                        + "، وليست قيمة دقيقة. المرجع المسجل هو " + reference
                        + "؛ وقد تقع القيمة الفعلية ضمن المرجع أو خارجه، فلا تكفي المعلومات المتاحة لتحديد ذلك. "
                        + "لا يوجد تصنيف محفوظ. راجع هذه النتيجة تحديدًا مع مختص صحي للحصول على تفسير أدق.",
                "Your " + name + " result was reported by the laboratory as " + result
                        + ", not as an exact measurement. The recorded reference is " + reference
                        + "; the actual value could fall within or outside it, so the available information cannot determine which. "
                        + "No classification is stored. Consider reviewing this specific result with your healthcare professional for a more precise interpretation.");
    }

    private String comparison(ResponseContext c, String comparator) {
        return switch (comparator) {
            case "LT" -> choose(c, "أقل من ", "less than ");
            case "LTE" -> choose(c, "أقل من أو يساوي ", "less than or equal to ");
            case "GT" -> choose(c, "أكبر من ", "greater than ");
            case "GTE" -> choose(c, "أكبر من أو يساوي ", "greater than or equal to ");
            default -> throw new IllegalArgumentException("Unsupported bounded comparison.");
        };
    }
    public String facts(ResponseContext c) {
        var lines = new ArrayList<String>();
        for (var m : c.measurements()) lines.add(measurement(c, m));
        for (var f : c.processedFacts()) {
            String label = switch (f.field()) {
                case "weightKg" -> choose(c, "الوزن المسجل", "Recorded weight");
                case "heightCm" -> choose(c, "الطول المسجل", "Recorded height");
                case "age" -> choose(c, "العمر المسجل", "Recorded age");
                case "healthScore" -> choose(c, "درجتك الصحية المسجلة", "Your recorded health score");
                case "overallStatus" -> choose(c, "الحالة الصحية المسجلة", "Recorded health status");
                default -> throw new IllegalArgumentException("Unsupported prepared fact.");
            };
            String unit = switch (f.field()) { case "weightKg" -> choose(c, " كغ", " kg");
                case "heightCm" -> choose(c, " سم", " cm"); default -> ""; };
            String value = f.value();
            if (f.field().equals("overallStatus")) value = switch (value) {
                case "GOOD" -> choose(c, "جيدة", "Good");
                case "ATTENTION" -> choose(c, "تحتاج إلى انتباه", "Needs attention");
                case "INCOMPLETE" -> choose(c, "غير مكتملة", "Incomplete");
                default -> value;
            };
            lines.add(label + ": " + value + unit + ".");
        }
        return String.join("\n", lines);
    }

    public String reportDetails(ResponseContext c) {
        return choose(c, "النتائج المحفوظة:", "Recorded results:") + "\n" + facts(c)
                + "\n\n" + choose(c, "هذه قائمة النتائج المحفوظة وليست تقييمًا طبيًا شاملًا. يمكنك السؤال عن أي تحليل على حدة.",
                        "These are the stored results, not a complete clinical assessment. You can ask about any individual test.");
    }

    String measurement(ResponseContext c, Measurement m) {
        String name = m.canonicalCode();
        String operator = switch (m.valueComparator() == null ? "" : m.valueComparator()) {
            case "EQ" -> ""; case "LT" -> "< "; case "LTE" -> "≤ "; case "GT" -> "> "; case "GTE" -> "≥ "; default -> null;
        };
        String result = m.value() == null ? name + ": " + choose(c, "لا توجد قيمة محفوظة.", "No stored value is available.")
                : operator == null ? name + ": " + choose(c,
                "توجد قيمة رقمية محفوظة، لكن نوع المقارنة غير متاح؛ لا يمكن عرضها كنتيجة دقيقة أو حدية.",
                "A numeric value is stored, but its comparator is unavailable; an exact or bounded result cannot be stated.")
                : name + ": " + operator + number(m.value()) + unit(m.unit()) + ".";
        if (m.storedFlag() != null) result += " " + choose(c, "التصنيف المحفوظ: ", "Stored flag: ")
                + switch (m.storedFlag()) { case "LOW" -> choose(c, "منخفض", "LOW");
                    case "NORMAL" -> choose(c, "ضمن المرجع", "NORMAL"); case "HIGH" -> choose(c, "مرتفع", "HIGH");
                    default -> throw new IllegalArgumentException("Unsupported stored flag."); } + ".";
        else result += " " + choose(c, "لا يوجد تصنيف محفوظ.", "No stored flag is available.");
        String reference = reference(c, m);
        if (!reference.isEmpty()) result += " " + choose(c, "المرجع المحفوظ: ", "Stored reference: ") + reference + unit(m.unit()) + ".";
        return result;
    }

    private String reference(ResponseContext c, Measurement m) {
        String rule = m.referenceRule();
        if ((rule == null || rule.equals("RANGE")) && m.referenceMin() != null && m.referenceMax() != null)
            return number(m.referenceMin()) + "–" + number(m.referenceMax());
        if (rule != null) return switch (rule) {
            case "LT", "LTE" -> m.referenceMin() == null && m.referenceMax() != null
                    ? (rule.equals("LT") ? "< " : "≤ ") + number(m.referenceMax()) : "";
            case "GT", "GTE" -> m.referenceMax() == null && m.referenceMin() != null
                    ? (rule.equals("GT") ? "> " : "≥ ") + number(m.referenceMin()) : "";
            default -> "";
        };
        // An absent reference rule cannot establish threshold strictness.
        if (m.referenceMin() != null) return choose(c, "الحد الأدنى ", "minimum ") + number(m.referenceMin());
        if (m.referenceMax() != null) return choose(c, "الحد الأعلى ", "maximum ") + number(m.referenceMax());
        return "";
    }
    private String unit(String unit) { return unit == null || unit.isBlank() ? "" : " " + unit; }
    private String number(Double value) { return BigDecimal.valueOf(value).stripTrailingZeros().toPlainString(); }
}
