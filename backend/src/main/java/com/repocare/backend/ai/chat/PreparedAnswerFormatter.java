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
    public String clarification(ResponseContext c) { return AiChatSafetyPolicy.clarification(c.language().answerLanguage()); }
    public String limitation(ResponseContext c) {
        if (c.purpose() == Purpose.CLARIFICATION) return clarification(c);
        if ("KNOWN_IDENTITY_OVERLAPS_MEDICAL_MEANING".equals(c.coverage().limitationReason()))
            return choose(c, "لم أتمكن من استخدام سؤالك بهذه الصياغة. أعد كتابته دون اسمك أو أي بيانات شخصية.",
                    "I couldn't use your question as written. Please ask it again without your name or other personal details.");
        if (c.purpose() == Purpose.FULL_REPORT_SUMMARY)
            return choose(c, "التقرير أطول من أن يُلخَّص هنا. جرّب السؤال عن مجموعة واحدة من النتائج أو عن نتيجة محددة.",
                    "This report is too long to summarize here. Try asking about one group of results or a single result.");
        if ("ROW_LIMIT_EXCEEDED".equals(c.coverage().limitationReason()) || "UTF8_LIMIT_EXCEEDED".equals(c.coverage().limitationReason()))
            return choose(c, "الإجابة أطول من أن تُعرض هنا. جرّب السؤال عن عدد أقل من النتائج.",
                    "This answer is too long to show here. Try asking about fewer results.");
        if (!c.measurements().isEmpty()) {
            if (!"REQUESTED_MEASUREMENT_UNAVAILABLE".equals(c.coverage().limitationReason()))
                return facts(c) + "\n" + choose(c, "تعذر عرض بعض النتائج بدقة.", "Some results could not be shown accurately.");
            var included = c.measurements().stream().map(Measurement::canonicalCode).toList();
            String missing = String.join(", ", c.question().canonicalCodes().stream().filter(code -> !included.contains(code))
                    .map(code -> ChatBiomarkerDisplayNames.name(code, c.language().answerLanguage())).toList());
            return facts(c) + "\n" + choose(c, "بعض النتائج المطلوبة غير موجودة في هذا التقرير: ",
                    "Some of the requested results are not in this report: ") + missing + ".";
        }
        // E4c: this fixed sentence follows the script of the current message ("help" with a report attached was
        // answered in Arabic by the resolver's tie default).
        var script = new com.repocare.backend.ai.response.ResponseLanguageResolver()
                .preferScript(c.language(), c.question().minimizedCurrentQuestion()).answerLanguage();
        return script == AnswerLanguage.AR ? "النتيجة المطلوبة غير متوفرة في هذا التقرير."
                : "The requested result is unavailable in this report.";
    }
    public static final String MEDICAL_FALLBACK_AR = "يمكنني تقديم معلومات صحية عامة، لكن لا يمكنني تشخيص الحالات أو وصف العلاج أو التوصية بتغييرات في الأدوية أو جرعات الإنسولين. استشر مختصًا صحيًا مؤهلًا لاتخاذ قرارات تخص حالتك.";

    public String medicalFallback(ResponseContext c) {
        return choose(c, MEDICAL_FALLBACK_AR, AiChatSafetyPolicy.MEDICAL_FALLBACK);
    }

    public String numericFallback(ResponseContext c) {
        String message = choose(c,
                "تعذر التحقق من الشرح. نتائجك المتاحة معروضة أدناه.",
                "The explanation could not be verified. Your available results are shown below.");
        return structured(c) ? layout(c, message, false) : facts(c) + "\n" + message;
    }

    /**
     * A personal explanation failed a safety check (PersonalClaimSafetyPolicy or the English AiChatSafetyPolicy): it is
     * dropped and the deterministic results stay, with the informational footer. No generated text and no repair call.
     */
    public String personalClaimFallback(ResponseContext c) {
        if (structured(c)) return layout(c, "", false);
        return facts(c) + "\n\n" + PersonalSourceFormatter.footer(c.language().answerLanguage());
    }

    /**
     * Q9: a personal explanation was rejected (any personal-claim, numeric-validation, safety-policy or no-data reason).
     * Never a bare fact: a deterministic explanation from the Report Insights knowledge base replaces it. A single
     * result gets what the marker measures and what its stored direction means, then the fact line and footer; a report
     * summary one knowledge-base sentence per result outside the reference range; a multi-result answer one paragraph
     * per result. No "could not be verified" wording and no generated text.
     */
    public String knowledgeBaseAnswer(ResponseContext c) {
        var language = c.language().answerLanguage();
        if (structured(c)) {
            boolean summary = c.purpose() == Purpose.FULL_REPORT_SUMMARY;
            var lines = new ArrayList<String>();
            for (var m : c.measurements()) {
                if (m.value() == null || summary && !abnormal(m)) continue;
                lines.add("**" + name(c, m) + ":** " + (summary ? KnowledgeBaseExplanations.direction(m, language)
                        : KnowledgeBaseExplanations.explanation(m, language)));
            }
            return layout(c, String.join("\n\n", lines), false);
        }
        var available = c.measurements().stream().filter(m -> m.value() != null).toList();
        String explanation = String.join("\n\n", available.stream()
                .map(m -> KnowledgeBaseExplanations.explanation(m, language)).toList());
        return (explanation.isBlank() ? "" : explanation + "\n\n") + facts(c) + "\n\n"
                + PersonalSourceFormatter.footer(language);
    }

    /**
     * Q9: "هل كبدي سليم؟" / "Are my kidneys ok?". Lab results alone cannot show whether an organ is healthy, so the
     * answer says so and shows the newest panel's results (only that panel's rows), with knowledge-base sentences for
     * results outside the reference range. Deterministic: no model call, no organ conclusion.
     */
    public String organAnswer(ResponseContext c, String panel) {
        var rows = c.measurements().stream().filter(m -> panel.equals(panel(m))).toList();
        var scoped = new ResponseContext(Purpose.FULL_REPORT_SUMMARY, c.language(), c.question(), rows, List.of(),
                List.of(), c.coverage(), c.guidance(), c.personalDataAvailable(), null, List.of());
        boolean kidney = "KFT".equals(panel);
        String lead = choose(c, kidney
                        ? "لا يمكن الحكم على صحة الكلى من نتائج التحاليل وحدها. هذه أحدث نتائج وظائف الكلى لديك، "
                            + "ويمكن لطبيبك أن يشرحها مع تاريخك الصحي."
                        : "لا يمكن الحكم على صحة الكبد من نتائج التحاليل وحدها. هذه أحدث نتائج وظائف الكبد لديك، "
                            + "ويمكن لطبيبك أن يشرحها مع تاريخك الصحي.",
                kidney ? "Kidney health can't be judged from lab results alone. Here are your latest kidney function "
                            + "results; your doctor can explain them together with your health history."
                        : "Liver health can't be judged from lab results alone. Here are your latest liver function "
                            + "results; your doctor can explain them together with your health history.");
        return lead + "\n\n" + knowledgeBaseAnswer(scoped);
    }

    /**
     * Q9 answer hygiene, deterministic: drops a footer or disclaimer the model wrote itself (the backend adds the one
     * footer) and, for a single result, a leading line that only restates the backend fact line.
     */
    public String withoutDuplicatedLines(ResponseContext c, String explanation) {
        if (explanation == null || explanation.isBlank()) return explanation;
        var lines = new ArrayList<>(List.of(explanation.strip().split("\\n")));
        while (!lines.isEmpty() && (lines.get(lines.size() - 1).isBlank() || modelFooter(lines.get(lines.size() - 1))))
            lines.remove(lines.size() - 1);
        lines.removeIf(line -> line.strip().equals(PersonalSourceFormatter.FOOTER_EN)
                || line.strip().equals(PersonalSourceFormatter.FOOTER_AR));
        if (!structured(c) && c.measurements().size() == 1) {
            int first = 0;
            while (first < lines.size() && lines.get(first).isBlank()) first++;
            if (first < lines.size() && restatesFact(c, c.measurements().get(0), lines.get(first))) lines.remove(first);
        }
        return String.join("\n", lines).strip();
    }

    private static final java.util.regex.Pattern MODEL_FOOTER = java.util.regex.Pattern.compile(
            "(?i)informational (?:purposes )?only|for (?:general )?information(?:al)? purposes|not (?:a )?(?:medical )?diagnosis"
            + "|not medical advice|does not replace|doesn t replace|consult (?:your|a) (?:doctor|healthcare)"
            + "|discuss (?:your|these|this|the) results? with your doctor"
            + "|معلومات تثقيفية|معلومات عامة|لأغراض تثقيفية|لاغراض تثقيفية|ليست تشخيص|ليس تشخيص|لا تغني عن|ناقش نتائجك مع طبيبك"
            + "|ناقش (?:هذه )?النتيجة مع طبيبك|استشر طبيبك");

    /** A short closing line in italics or a disclaimer-only line ("_Informational only…_", "*هذه معلومات تثقيفية*"). */
    private static boolean modelFooter(String line) {
        String text = line.strip();
        if (text.length() > 220) return false;
        boolean italic = text.length() > 2 && (text.startsWith("_") && text.endsWith("_")
                || text.startsWith("*") && text.endsWith("*") && !text.startsWith("**"));
        boolean disclaimer = text.startsWith("⚠") || text.startsWith("ملاحظة:") || text.startsWith("Note:")
                || text.startsWith("Disclaimer") || text.startsWith("تنبيه:");
        return (italic || disclaimer) && MODEL_FOOTER.matcher(text).find();
    }

    /** A short line naming the marker and its exact value: the backend fact line already says this. */
    private boolean restatesFact(ResponseContext c, Measurement m, String line) {
        if (m.value() == null) return false;
        String text = EmergencySignalDetector.normalize(line);
        if (text.isEmpty() || line.strip().length() > 200) return false;
        String value = EmergencySignalDetector.normalize(number(m.value()));
        boolean hasValue = java.util.regex.Pattern.compile("(?<![\\p{N}])" + java.util.regex.Pattern.quote(value)
                + "(?![\\p{N}])").matcher(text).find();
        var names = new ArrayList<String>();
        if (m.displayName() != null) names.add(m.displayName());
        for (var l : AnswerLanguage.values()) {
            try {
                names.add(ChatBiomarkerDisplayNames.name(m.canonicalCode(), l));
            } catch (IllegalArgumentException unknown) {
                // A code without a chat display name keeps its stored display name only.
            }
        }
        boolean hasName = names.stream().filter(n -> !n.isBlank()).map(EmergencySignalDetector::normalize)
                .anyMatch(text::contains);
        // Only a fact-shaped line: a sentence that goes on to explain (more than about 20 words) is kept.
        return hasValue && hasName && text.split(" ").length <= 20;
    }

    /** A general-knowledge explanation was rejected (Mayo or a named source): the stored results stay, if any. */
    public String generalKnowledgeFallback(ResponseContext c) {
        String message = GeneralKnowledgePolicy.fallback(c.language().answerLanguage());
        boolean personal = !c.measurements().isEmpty() || !c.processedFacts().isEmpty();
        if (c.purpose() == Purpose.FULL_REPORT_SUMMARY || structured(c)) return layout(c, message, false);
        return personal ? facts(c) + "\n" + message : message;
    }

    /** The backend-owned general-information line, appended after an accepted general-knowledge answer. */
    public String withGeneralKnowledgeNote(ResponseContext c, String answer) {
        return answer + "\n\n" + GeneralKnowledgePolicy.note(c.language().answerLanguage());
    }

    public String validatedPersonalAnswer(ResponseContext c, java.util.List<String> educationQuotes, String explanation) {
        String narrative = cleanLabels(c, new ComparatorNarrativePresentation().render(
                omitDuplicateMissingList(c, explanation), c, this));
        // Q10 (live H5): an Arabic answer never shows English quotation text. The structured quotes were already
        // validated as verbatim; they stay out of the visible Arabic answer, and so does a quoted English span the
        // model pasted into its Arabic explanation (that sentence is dropped).
        if (arabic(c)) {
            String withoutQuotes = withoutEnglishQuotations(narrative);
            var arabicQuotes = educationQuotes.stream().filter(q -> !englishText(q)).toList();
            boolean removed = !withoutQuotes.equals(narrative) || arabicQuotes.size() < educationQuotes.size();
            narrative = withoutQuotes;
            educationQuotes = arabicQuotes;
            // Nothing Arabic left to explain: the Q9 knowledge-base explanation, never a bare fact line.
            if (removed && narrative.isBlank() && educationQuotes.isEmpty()) return knowledgeBaseAnswer(c);
        }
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

    /** A quoted span of at least four words: «…», “…” or "…". */
    private static final java.util.regex.Pattern QUOTED = java.util.regex.Pattern.compile("[«“\"]([^«»“”\"\\n]{12,})[»”\"]");

    /** English text: Latin letters, no Arabic letters, at least four words. */
    static boolean englishText(String text) {
        if (text == null) return false;
        boolean latin = text.codePoints().anyMatch(cp -> Character.UnicodeScript.of(cp) == Character.UnicodeScript.LATIN);
        boolean arabic = text.codePoints().anyMatch(cp -> Character.UnicodeScript.of(cp) == Character.UnicodeScript.ARABIC);
        return latin && !arabic && text.strip().split("\\s+").length >= 4;
    }

    /** Q10: drops each sentence of an Arabic explanation that quotes English text (deterministic; no repair call). */
    static String withoutEnglishQuotations(String text) {
        if (text == null || text.isEmpty()) return text == null ? "" : text;
        StringBuilder out = new StringBuilder();
        var m = QUOTED.matcher(text);
        int kept = 0, from = 0;
        while (from < text.length() && m.find(from)) {
            if (!englishText(m.group(1))) { from = m.end(); continue; }
            int start = m.start();
            while (start > kept && ".!?؟\n".indexOf(text.charAt(start - 1)) < 0) start--;
            int end = m.end();
            while (end < text.length() && ".!?؟\n".indexOf(text.charAt(end)) < 0) end++;
            if (end < text.length() && text.charAt(end) != '\n') end++;
            out.append(text, kept, start);
            kept = end;
            from = end;
        }
        if (kept == 0) return text;
        out.append(text.substring(kept));
        return out.toString().replaceAll("[ \\t]+\\n", "\n").replaceAll("\\n{3,}", "\n\n").replaceAll(" {2,}", " ").strip();
    }

    public String personalFindings(ResponseContext c) {
        return facts(c);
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
                // healthScore is the Heart Health Score (shared/domain/health-summary.md); same name as everywhere else.
                case "healthScore" -> choose(c, "درجة صحة القلب لديك", "Your Heart Health Score");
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
                ? choose(c, "ضمن المرجع", "within the reference range") : flag(c, m)) + indeterminate(c, m)
                + referenceSuffix(c, m, false) + "." + olderReportDate(c, m);
    }

    /** The one place a bounded value without a stored flag is called unclassifiable; printed once per value. */
    private String indeterminate(ResponseContext c, Measurement m) {
        return BoundedResultUncertainty.indeterminate(m)
                ? choose(c, "؛ لا يمكن تصنيفها من هذه النتيجة", "; cannot be classified from this result") : "";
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
        boolean brief = brief(c);
        // E3b: a brief summary lists only rows that are not a plain within-range value (no stored flag, or a bound).
        var other = c.measurements().stream().filter(m -> m.value() != null && !abnormal(m))
                .filter(m -> !brief || !plainNormal(m)).toList();
        if (!other.isEmpty()) sections.add(choose(c, "**باقي النتائج**", "**Other results**") + "\n\n"
                + String.join("\n", other.stream().map(m -> otherResult(c, m, compact)).toList()));
        if (!c.processedFacts().isEmpty()) sections.add(String.join("\n", processedFacts(c)));
        if (brief) {
            long normal = c.measurements().stream().filter(m -> m.value() != null && plainNormal(m)).count();
            int absent = missingNames(c).size();
            if (normal > 0) sections.add(unlistedNormalCount(c, normal));
            if (absent > 0) sections.add(missingCount(c, absent));
            if (normal > 0 || absent > 0) sections.add(choose(c, "اكتب «وضح أكثر» لعرض كل النتائج.",
                    "Ask “explain more” to see every result."));
        } else {
            String missing = missing(c);
            if (!missing.isEmpty()) sections.add(missing);
        }
        sections.add(PersonalSourceFormatter.footer(c.language().answerLanguage()));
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

    /**
     * E3b: a full report summary asked again SHORTER or SIMPLER (a REPHRASE). Every result outside the reference range,
     * every result without a stored flag and every bounded value keeps its row exactly as in the full summary; plain
     * within-range values and missing results become one count line each. MORE_DETAIL keeps the full list.
     */
    private static boolean brief(ResponseContext c) {
        return c.purpose() == Purpose.FULL_REPORT_SUMMARY && c.responseStyle() != null
                && c.responseStyle().style() != com.repocare.backend.ai.response.ResponseStyle.MORE_DETAIL;
    }

    /** A stored NORMAL value stated exactly (comparator EQ): the only rows a brief summary counts instead of listing. */
    private static boolean plainNormal(Measurement m) {
        return "NORMAL".equals(m.storedFlag()) && "EQ".equals(m.valueComparator());
    }

    private String unlistedNormalCount(ResponseContext c, long n) {
        return choose(c, n == 1 ? "نتيجة واحدة ضمن المرجع غير معروضة هنا." : n == 2 ? "نتيجتان ضمن المرجع غير معروضتين هنا."
                        : isolate(c, "" + n) + " نتائج ضمن المرجع غير معروضة هنا.",
                n == 1 ? "1 result within the reference range is not listed here."
                        : n + " results within the reference range are not listed here.");
    }

    private String missingCount(ResponseContext c, int n) {
        return choose(c, n == 1 ? "نتيجة واحدة غير متوفرة في هذا التقرير." : n == 2 ? "نتيجتان غير متوفرتين في هذا التقرير."
                        : isolate(c, "" + n) + " نتائج غير متوفرة في هذا التقرير.",
                n == 1 ? "1 result is not available in this report." : n + " results are not available in this report.");
    }

    private String outputLimit(ResponseContext c) {
        return choose(c, "نتائجك أكثر من أن تُعرض كلها هنا. جرّب السؤال عن مجموعة واحدة من النتائج.",
                "There are too many results to show here. Try asking about one group of results.");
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
        if (normal == available.size()) return heading + choose(c, "جميع نتائجك ضمن المرجع.",
                "All your results are within the reference range.");
        String result = heading + choose(c,
                isolate(c, "" + normal) + " من " + isolate(c, "" + available.size()) + " نتيجة ضمن المرجع، "
                        + (outside == 0 ? "ولا توجد نتائج خارجه." : outside == 1 ? "ونتيجة واحدة خارجه."
                            : outside == 2 ? "ونتيجتان خارجه." : "و" + isolate(c, "" + outside) + " نتائج خارجه."),
                normal + " of your " + available.size() + " results " + (normal == 1 ? "is" : "are")
                        + " within the reference range; " + outside + (outside == 1 ? " is" : " are") + " outside it.");
        if (unclassified > 0) result += choose(c,
                unclassified == 1 ? " هناك نتيجة واحدة بدون تصنيف في التقرير." : unclassified == 2 ? " هناك نتيجتان بدون تصنيف في التقرير."
                        : " " + isolate(c, "" + unclassified) + " نتائج بدون تصنيف في التقرير.",
                " " + unclassified + (unclassified == 1 ? " result has" : " results have") + " no classification in the report.");
        return result;
    }

    private String otherResult(ResponseContext c, Measurement m, boolean compact) {
        String result = "- " + name(c, m) + ": " + value(c, m);
        if (compact) return result + (m.storedFlag() == null ? indeterminate(c, m) : "");
        result += referenceSuffix(c, m, m.storedFlag() == null);
        if (m.storedFlag() == null) result += " — " + flag(c, m) + indeterminate(c, m);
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
        if (m.storedFlag() == null) return choose(c, "بدون تصنيف في التقرير", "no classification in the report");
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
