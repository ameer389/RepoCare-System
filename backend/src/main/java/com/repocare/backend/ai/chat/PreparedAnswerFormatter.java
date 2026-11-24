package com.repocare.backend.ai.chat;

import com.repocare.backend.ai.response.ResponseContext;
import com.repocare.backend.ai.response.ResponseContext.*;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** Natural explanation accompanies complete backend-authoritative results. */
public final class PreparedAnswerFormatter {
    private static final java.util.Map<String, String> PANELS = new com.repocare.backend.report.rules.BiomarkerCatalog()
            .all().stream().collect(java.util.stream.Collectors.toUnmodifiableMap(d -> d.code(), d -> d.panelType().name()));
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
            String missing = String.join(", ", c.question().canonicalCodes().stream().filter(code -> !included.contains(code))
                    .map(code -> ChatBiomarkerDisplayNames.name(code, c.language().answerLanguage())).toList());
            return facts(c) + "\n" + choose(c, "النتائج المطلوبة غير المتاحة في التقرير المحدد: ",
                    "Requested results unavailable in the selected report: ") + missing + ".";
        }
        return choose(c, "النتيجة المطلوبة غير متوفرة في هذا التقرير.", "The requested result is unavailable in this report.");
    }
    public static final String MEDICAL_FALLBACK_AR = "يمكنني تقديم معلومات صحية عامة، لكن لا يمكنني تشخيص الحالات أو وصف العلاج أو التوصية بتغييرات في الأدوية أو جرعات الإنسولين. استشر مختصًا صحيًا مؤهلًا لاتخاذ قرارات تخص حالتك.";

    public String medicalFallback(ResponseContext c) {
        return choose(c, MEDICAL_FALLBACK_AR, AiChatSafetyPolicy.MEDICAL_FALLBACK);
    }

    public String numericFallback(ResponseContext c) {
        String message = choose(c,
                "تعذر التحقق من الملخص المولد. أعرض النتائج المحفوظة فقط، دون تفسير طبي شامل.",
                "The explanation could not be verified. Your available results are shown below.");
        return structured(c) ? layout(c, message, false) : facts(c) + "\n" + message;
    }

    public String medicalFallbackWithResults(ResponseContext c) {
        return layout(c, medicalFallback(c), false);
    }

    public String referenceUnavailableWithFacts(ResponseContext c) {
        return structured(c) ? layout(c, referenceUnavailable(c), false) : facts(c) + "\n" + referenceUnavailable(c);
    }

    public String validatedPersonalAnswer(ResponseContext c, java.util.List<String> educationQuotes, String explanation) {
        String narrative = cleanLabels(c, new ComparatorNarrativePresentation().render(
                omitDuplicateMissingList(c, explanation), c, this));
        for (String quote : educationQuotes) {
            // Never rewrite an attributed verbatim excerpt to remove internal wording.
            if (!quote.equals(cleanLabels(c, quote))) continue;
            narrative += "\n\n" + choose(c,
                "للتوضيح العام، تذكر مختبرات مايو كلينك: «", "For general reference, Mayo Clinic Laboratories states: “")
                + quote + choose(c, "»", "”");
        }
        narrative = narrative.strip();
        if (!structured(c)) return narrative.isBlank() ? facts(c) : narrative + "\n\n" + facts(c);
        return layout(c, narrative, false);
    }

    public String personalFindings(ResponseContext c) {
        return facts(c);
    }

    String uncertainty(ResponseContext c, Measurement m) {
        String name = name(c, m);
        String result = arabic(c) ? isolate(c, operator(m.valueComparator()) + number(m.value()) + unit(m.unit()))
                : comparison(c, m.valueComparator()) + number(m.value()) + unit(m.unit());
        String reference = "RANGE".equals(m.referenceRule())
                ? number(m.referenceMin()) + "–" + number(m.referenceMax()) + unit(m.unit())
                : comparison(c, m.referenceRule()) + number(
                        m.referenceMin() == null ? m.referenceMax() : m.referenceMin()) + unit(m.unit());
        if (arabic(c)) reference = isolate(c, reference(c, m) + unit(m.unit()));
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
        if (structured(c)) return layout(c, "", false);
        var lines = new ArrayList<String>();
        for (var m : c.measurements()) lines.add(measurement(c, m));
        lines.addAll(processedFacts(c));
        return String.join("\n", lines);
    }

    private List<String> processedFacts(ResponseContext c) {
        var lines = new ArrayList<String>();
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
            lines.add(label + ": " + (f.field().equals("overallStatus") ? value : isolate(c, value + unit)) + ".");
        }
        return lines;
    }

    public String reportDetails(ResponseContext c) {
        return layout(c, "", false);
    }

    public boolean canRenderReport(ResponseContext c) { return !reportDetails(c).equals(outputLimit(c)); }

    String measurement(ResponseContext c, Measurement m) {
        String label = "**" + choose(c, "نتيجة " + name(c, m), "Your " + name(c, m)) + ":** ";
        if (m.value() == null) return label + choose(c, "غير متوفرة في هذا التقرير.", "Not available in this report.");
        return label + value(c, m) + " — " + ("NORMAL".equals(m.storedFlag())
                ? choose(c, "ضمن المرجع", "within the reference range") : flag(c, m))
                + referenceSuffix(c, m, false) + "." + olderReportDate(c, m);
    }

    // A result taken from an older report than the latest one names that report's date.
    private String olderReportDate(ResponseContext c, Measurement m) {
        if (m.reportDate() == null || !NEWEST_REPORT_WITH_RESULT.equals(c.coverage().scope())) return "";
        return choose(c, " من تقريرك بتاريخ " + isolate(c, m.reportDate()) + ".", " From your report dated " + m.reportDate() + ".");
    }

    /** Mirrors ResponseContextPreparationService.NEWEST_REPORT_WITH_RESULT. */
    static final String NEWEST_REPORT_WITH_RESULT = "NEWEST_REPORT_WITH_RESULT";

    private boolean structured(ResponseContext c) {
        return c.purpose() == Purpose.FULL_REPORT_SUMMARY || c.purpose() == Purpose.MULTI_RESULT_REQUEST
                || c.measurements().size() > 1;
    }

    private String layout(ResponseContext c, String narrative, boolean compact) {
        List<String> sections = new ArrayList<>();
        sections.add(summary(c));
        var outside = c.measurements().stream().filter(m -> m.value() != null && abnormal(m)).toList();
        if (!outside.isEmpty()) sections.add(choose(c, "**نتائج خارج المرجع**", "**Outside the reference range**")
                + "\n\n" + String.join("\n", outside.stream().map(m -> "- **" + name(c, m) + ":** "
                        + value(c, m) + " — " + flag(c, m) + referenceSuffix(c, m, true)).toList()));
        if (!narrative.isBlank()) sections.add(narrative);
        var other = c.measurements().stream().filter(m -> m.value() != null && !abnormal(m)).toList();
        if (!other.isEmpty()) sections.add(choose(c, "**باقي النتائج**", "**Other results**") + "\n\n"
                + String.join("\n", other.stream().map(m -> otherResult(c, m, compact)).toList()));
        if (!c.processedFacts().isEmpty()) sections.add(String.join("\n", processedFacts(c)));
        String missing = missing(c);
        if (!missing.isEmpty()) sections.add(missing);
        sections.add(choose(c, "_معلومات تثقيفية وليست تشخيصًا. ناقش نتائجك مع طبيبك._",
                "_Informational only, not a diagnosis. Discuss your results with your doctor._"));
        String answer = String.join("\n\n", sections);
        if (answer.length() <= 8000) return answer;
        // Preserve every abnormal result. Compact other rows before reducing explanation space.
        if (!compact) return layout(c, narrative, true);
        if (!narrative.isEmpty()) {
            int allowed = 8000 - (answer.length() - narrative.length());
            String shortened = completeParagraphs(narrative, allowed);
            return layout(c, shortened, true);
        }
        // Do not advertise an incomplete oversized result set as a complete report.
        return outputLimit(c);
    }

    private String outputLimit(ResponseContext c) {
        return choose(c, "لا يمكن عرض جميع النتائج ضمن الحدود الحالية. اسأل عن مجموعة محددة من النتائج.",
                "All results cannot fit within the current limits. Please ask about a specific group of results.");
    }

    private String completeParagraphs(String text, int budget) {
        if (budget <= 0) return "";
        StringBuilder kept = new StringBuilder();
        // Never split a sentence, Markdown paragraph, numerical span, or source quotation.
        String[] paragraphs = text.split("\\n\\s*\\n");
        for (int i = 0; i < paragraphs.length; i++) {
            String paragraph = paragraphs[i];
            // Appended source excerpts may themselves contain paragraph breaks. Keep that tail atomic.
            boolean quotation = paragraph.startsWith("For general reference, Mayo Clinic Laboratories states:")
                    || paragraph.startsWith("للتوضيح العام، تذكر مختبرات مايو كلينك:");
            if (quotation) paragraph = String.join("\n\n", java.util.Arrays.copyOfRange(paragraphs, i, paragraphs.length));
            String next = (kept.isEmpty() ? "" : "\n\n") + paragraph;
            if (kept.length() + next.length() > budget) break;
            kept.append(next);
            if (quotation) break;
        }
        return kept.toString();
    }

    private String summary(ResponseContext c) {
        var available = c.measurements().stream().filter(m -> m.value() != null).toList();
        long normal = available.stream().filter(m -> "NORMAL".equals(m.storedFlag())).count();
        long outside = available.stream().filter(this::abnormal).count();
        long unclassified = available.size() - normal - outside;
        String heading = choose(c, "**الخلاصة:** ", "**Summary:** ");
        if (available.isEmpty()) return heading + choose(c, "لا تتوفر نتائج رقمية في هذا التقرير.", "No numerical results are available in this report.");
        if (normal == available.size()) return heading + choose(c, "جميع نتائجك المحفوظة ضمن المرجع.",
                "All your stored results are within the reference range.");
        String result = heading + choose(c,
                isolate(c, "" + normal) + " من " + isolate(c, "" + available.size()) + " نتيجة ضمن المرجع، "
                        + (outside == 0 ? "ولا توجد نتائج خارجه." : outside == 1 ? "ونتيجة واحدة خارجه."
                            : outside == 2 ? "ونتيجتان خارجه." : "و" + isolate(c, "" + outside) + " نتائج خارجه."),
                normal + " of your " + available.size() + " results " + (normal == 1 ? "is" : "are")
                        + " within the reference range; " + outside + (outside == 1 ? " is" : " are") + " outside it.");
        if (unclassified > 0) result += choose(c,
                unclassified == 1 ? " هناك نتيجة واحدة بدون تصنيف محفوظ." : unclassified == 2 ? " هناك نتيجتان بدون تصنيف محفوظ."
                        : " " + isolate(c, "" + unclassified) + " نتائج بدون تصنيف محفوظ.",
                " " + unclassified + (unclassified == 1 ? " result has" : " results have") + " no stored classification.");
        return result;
    }

    private String otherResult(ResponseContext c, Measurement m, boolean compact) {
        String result = "- " + name(c, m) + ": " + value(c, m);
        if (compact) return result;
        result += referenceSuffix(c, m, m.storedFlag() == null);
        if (m.storedFlag() == null) result += " — " + flag(c, m)
                + (BoundedResultUncertainty.applies(m) ? choose(c, "؛ لا يمكن تصنيفها", "; cannot be classified") : "");
        return result;
    }

    private List<String> missingNames(ResponseContext c) {
        return c.measurements().stream().filter(m -> m.value() == null)
                .filter(m -> c.purpose() != Purpose.FULL_REPORT_SUMMARY || c.measurements().stream().anyMatch(a ->
                        a.value() != null && Objects.equals(a.sourceLabel(), m.sourceLabel())
                        && panel(m) != null && panel(m).equals(panel(a))))
                .filter(m -> !Set.of("GLUCOSE_RANDOM", "GLUCOSE_UNSPECIFIED", "GLUCOSE_POSTPRANDIAL_2H").contains(m.canonicalCode())
                        || c.measurements().stream().noneMatch(a -> "GLUCOSE_FASTING".equals(a.canonicalCode())
                            && a.value() != null && Objects.equals(a.sourceLabel(), m.sourceLabel())))
                .map(m -> name(c, m)).distinct().toList();
    }

    private String missing(ResponseContext c) {
        var absent = missingNames(c);
        return absent.isEmpty() ? "" : choose(c, "**غير متوفرة في هذا التقرير:** ", "**Not available in this report:** ")
                + String.join(choose(c, "، ", ", "), absent) + ".";
    }

    // Remove only explicitly labelled enumerations of known missing names, preserving following education.
    private String omitDuplicateMissingList(ResponseContext c, String explanation) {
        if (explanation == null || !structured(c)) return explanation;
        var names = new java.util.HashSet<>(missingNames(c));
        if (names.isEmpty()) return explanation;
        // The observed Arabic list uses the common English eGFR abbreviation.
        if (names.contains(ChatBiomarkerDisplayNames.name("EGFR", c.language().answerLanguage()))) names.add("eGFR");
        String[] blocks = explanation.split("\\n\\s*\\n", -1);
        var kept = new ArrayList<String>();
        for (int i = 0; i < blocks.length; i++) {
            String block = blocks[i];
            int newline = block.indexOf('\n');
            String heading = plainListText(newline < 0 ? block : block.substring(0, newline));
            boolean missingHeading = Set.of("Missing Values", "Unavailable measurements", "Not available in this report",
                    "القيم غير المتوفرة", "القياسات غير المتوفرة", "البيانات غير المتوفرة", "غير متوفرة في هذا التقرير").contains(heading);
            if (missingHeading) {
                String list = newline < 0 ? (i + 1 < blocks.length ? blocks[i + 1] : "") : block.substring(newline + 1);
                String remainder = afterMissingEnumeration(list, names);
                if (remainder != null) {
                    if (newline < 0) i++;
                    if (!remainder.isBlank()) kept.add(remainder);
                    continue;
                }
            }
            kept.add(block);
        }
        return String.join("\n\n", kept);
    }

    private String afterMissingEnumeration(String text, Set<String> names) {
        String prefix = "The following measurements are not available in this report: ";
        if (text.startsWith(prefix)) {
            int end = text.indexOf('.', prefix.length());
            if (end < 0 || end + 1 < text.length() && !Character.isWhitespace(text.charAt(end + 1))) return null;
            String list = text.substring(prefix.length(), end);
            String[] items = list.split(", ", -1);
            for (int i = 0; i < items.length; i++) {
                String item = items[i];
                if (i == items.length - 1 && item.startsWith("and ")) item = item.substring(4);
                if (!names.contains(item)) return null;
            }
            return text.substring(end + 1).stripLeading();
        }
        if (text.startsWith("- ") || text.startsWith("* ")) {
            String[] lines = text.split("\n", -1);
            int end = 0;
            while (end < lines.length && (lines[end].startsWith("- ") || lines[end].startsWith("* "))) {
                if (!names.contains(plainListText(lines[end]))) return null;
                end++;
            }
            return String.join("\n", java.util.Arrays.copyOfRange(lines, end, lines.length));
        }
        String[] items = text.split("[,،\\n]", -1);
        return java.util.Arrays.stream(items).allMatch(item -> names.contains(plainListText(item))) ? "" : null;
    }

    private String plainListText(String text) {
        String value = text.strip();
        if (value.startsWith("### ")) value = value.substring(4);
        else if (value.startsWith("## ")) value = value.substring(3);
        if (value.startsWith("- ") || value.startsWith("* ")) value = value.substring(2);
        if (value.endsWith(":" ) || value.endsWith(".")) value = value.substring(0, value.length() - 1);
        if (value.startsWith("**") && value.endsWith("**") && value.length() >= 4)
            value = value.substring(2, value.length() - 2);
        if (value.endsWith(":")) value = value.substring(0, value.length() - 1);
        return value.strip();
    }

    private String name(ResponseContext c, Measurement m) {
        return ChatBiomarkerDisplayNames.name(m.canonicalCode(), c.language().answerLanguage());
    }
    private String panel(Measurement m) { return m.panelType() == null ? PANELS.get(m.canonicalCode()) : m.panelType(); }
    private boolean abnormal(Measurement m) { return "HIGH".equals(m.storedFlag()) || "LOW".equals(m.storedFlag()); }
    private String flag(ResponseContext c, Measurement m) {
        if (m.storedFlag() == null) return choose(c, "بدون تصنيف محفوظ", "no stored classification");
        return switch (m.storedFlag()) {
            case "HIGH" -> choose(c, "مرتفع ↑", "High ↑");
            case "LOW" -> choose(c, "منخفض ↓", "Low ↓");
            case "NORMAL" -> choose(c, "ضمن المرجع", "Normal");
            default -> throw new IllegalArgumentException("Unsupported stored flag.");
        };
    }
    private String value(ResponseContext c, Measurement m) {
        String operator = operator(m.valueComparator());
        return operator == null ? choose(c, "نوع المقارنة غير متاح؛ لا يمكن عرض النتيجة بدقة", "Comparator unavailable; the result cannot be stated accurately")
                : isolate(c, operator + number(m.value()) + unit(m.unit()));
    }
    private String operator(String comparator) {
        return switch (comparator == null ? "" : comparator) {
            case "EQ" -> ""; case "LT" -> "< "; case "LTE" -> "≤ "; case "GT" -> "> "; case "GTE" -> "≥ "; default -> null;
        };
    }
    private String referenceSuffix(ResponseContext c, Measurement m, boolean label) {
        String text = reference(c, m);
        return text.isEmpty() ? "" : " (" + (label ? choose(c, "المرجع ", "reference ") : "") + isolate(c, text) + ")";
    }
    private String isolate(ResponseContext c, String text) { return arabic(c) ? "\u2066" + text + "\u2069" : text; }
    private String cleanLabels(ResponseContext c, String text) {
        String[] labels = {"RepoCare stored facts (selected)", "General educational information", "Recorded results",
                "Stored flag", "Stored reference", "selected source"};
        String[] replacements = {choose(c, "نتائجك", "Your results"), choose(c, "معلومات توضيحية", "Explanation"),
                choose(c, "نتائجك", "Your results"), choose(c, "التصنيف", "Classification"),
                choose(c, "المرجع", "Reference"), choose(c, "هذا التقرير", "this report")};
        for (int i = 0; i < labels.length; i++) text = text.replaceAll("(?i)" + java.util.regex.Pattern.quote(labels[i]),
                java.util.regex.Matcher.quoteReplacement(replacements[i]));
        return text;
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
