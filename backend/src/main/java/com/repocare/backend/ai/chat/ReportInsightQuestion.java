package com.repocare.backend.ai.chat;

import java.util.regex.Pattern;

/**
 * The app's "Ask about this" REPORT_INSIGHT question names a biomarker and then pastes the insight text after a
 * colon. That pasted text is untrusted and is never used for routing, selection, prompts or the answer: it is
 * replaced by the app's own single-biomarker question template (chatBiomarkerQuestion) for the named biomarker.
 * Any other question is returned unchanged.
 */
public final class ReportInsightQuestion {
    private static final Pattern ENGLISH = Pattern.compile(
            "(?is)\\A\\s*please explain the following information about (.{1,80}?) from my medical report in more detail\\s*:.*");
    private static final Pattern ARABIC = Pattern.compile(
            "(?s)\\A\\s*اشرح لي بشكل أوسع المعلومة التالية عن (.{1,80}?) الموجودة في تقريري الطبي\\s*:.*");

    private ReportInsightQuestion() { }

    public static String scope(String question) {
        if (question == null) return null;
        var english = ENGLISH.matcher(question);
        if (english.matches()) return "Please explain " + english.group(1).strip() + " in my medical report in more detail.";
        var arabic = ARABIC.matcher(question);
        if (arabic.matches()) return "اشرح لي " + arabic.group(1).strip() + " الموجود في تقريري الطبي بشكل أوسع.";
        return question;
    }
}
