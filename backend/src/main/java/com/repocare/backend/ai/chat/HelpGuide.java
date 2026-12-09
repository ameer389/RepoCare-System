package com.repocare.backend.ai.chat;

import com.repocare.backend.ai.response.ResponseContext.AnswerLanguage;

/**
 * E4c: the fixed, localized answer to a generic help request ({@link HelpRequests}). No model call and no values: with an
 * attached report, three or four example questions about that report (one names a biomarker the report holds, by its
 * display name only); without one, what RepoCare chat can do. Every guide ends with the emergency line, because a bare
 * "help" / "ساعدني" can be a cry for help.
 */
public final class HelpGuide {

    private HelpGuide() { }

    /** biomarkerName: the localized display name of a result the attached report holds, or null when it holds none. */
    public static String report(AnswerLanguage language, String biomarkerName) {
        boolean arabic = language == AnswerLanguage.AR;
        var text = new StringBuilder(arabic
                ? "يمكنني مساعدتك في فهم هذا التقرير. يمكنك أن تسأل مثلًا:\n- «اشرح لي هذا التقرير»\n"
                : "I can help you understand this report. You could ask, for example:\n- \"Explain this report\"\n");
        if (biomarkerName != null) text.append(arabic
                ? "- «ماذا يعني " + biomarkerName + "؟»\n- «هل " + biomarkerName + " عندي طبيعي؟»\n"
                : "- \"What does " + biomarkerName + " mean?\"\n- \"Is my " + biomarkerName + " normal?\"\n");
        text.append(arabic ? "- «باختصار» (بعد أي إجابة، لنسخة أقصر)\n"
                : "- \"In short\" (after any answer, for a shorter version)\n");
        return text.append('\n').append(footer(language)).toString();
    }

    /** What RepoCare chat can do, without an attached report. */
    public static String general(AnswerLanguage language) {
        String body = language == AnswerLanguage.AR
                ? "يمكنني مساعدتك في أسئلتك الصحية ونتائجك في RepoCare، مثلًا:\n"
                    + "- شرح آخر تقرير لك: «اشرح لي آخر تقرير»\n"
                    + "- شرح نتيجة من نتائجك: «هل ALT عندي مرتفع؟»\n"
                    + "- أسئلة صحية عامة: «ما هو الكوليسترول؟»\n"
                    + "- قراءات السوار والتنبيهات الصحية: «عندي تنبيهات صحية؟»\n"
                : "I can help with your health questions and your RepoCare results, for example:\n"
                    + "- Explain your latest report: \"Explain my latest report\"\n"
                    + "- Explain one of your results: \"Is my ALT high?\"\n"
                    + "- General health questions: \"What is cholesterol?\"\n"
                    + "- Your band readings and health alerts: \"What are my latest band readings?\"\n";
        return body + "\n" + footer(language);
    }

    private static String footer(AnswerLanguage language) {
        return (language == AnswerLanguage.AR
                ? "لا أقدّم تشخيصًا ولا أصف علاجًا؛ لما يخصك ناقش نتائجك مع طبيبك."
                : "I don't diagnose conditions or prescribe treatment; for advice about you, talk to your doctor.")
                + "\n" + EmergencySignalDetector.emergencyLine(language);
    }
}
