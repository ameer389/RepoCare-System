package com.repocare.backend.ai.chat;

import com.repocare.backend.ai.response.ResponseContext.AnswerLanguage;
import com.repocare.backend.ai.response.ResponseContext.Measurement;
import com.repocare.backend.insight.knowledge.BiomarkerInsightEntry;
import com.repocare.backend.insight.knowledge.BiomarkerInsightKnowledgeBase;
import com.repocare.backend.insight.knowledge.LocalizedText;
import java.util.Optional;

/**
 * Deterministic explanations from the Report Insights knowledge base (RC_INSIGHTS_V1, read only). Used when a generated
 * personal explanation is rejected: the user still gets what the marker measures and what the stored direction (high,
 * low, within the range) generally means, never a bare fact. The texts are backend-owned and reviewed (the same texts
 * the Report Insights screen shows), so no generated-text check runs on them.
 */
public final class KnowledgeBaseExplanations {

    // Source-neutral on purpose: the stored flag can come from the report's range, a trusted fallback range or
    // RepoCare's built-in bands, and the chat context has no referenceSource to tell them apart (RI-1, HS-1).
    static final String HIGH_EN = "This result is above its reference range. Your doctor can explain what "
            + "it means for you.";
    static final String HIGH_AR = "هذه النتيجة أعلى من المرجع. يمكن لطبيبك أن يوضح ما تعنيه بالنسبة لك.";
    static final String LOW_EN = "This result is below its reference range. Your doctor can explain what "
            + "it means for you.";
    static final String LOW_AR = "هذه النتيجة أقل من المرجع. يمكن لطبيبك أن يوضح ما تعنيه بالنسبة لك.";
    static final String NORMAL_EN = "This result is within its reference range.";
    static final String NORMAL_AR = "هذه النتيجة ضمن المرجع.";
    static final String UNCLASSIFIED_EN = "This result has no classification in the report.";
    static final String UNCLASSIFIED_AR = "هذه النتيجة بدون تصنيف في التقرير.";

    private KnowledgeBaseExplanations() { }

    /** Loaded once from the classpath (the same resource as the Report Insights bean; read only). */
    private static final class Holder {
        static final BiomarkerInsightKnowledgeBase KNOWLEDGE = new BiomarkerInsightKnowledgeBase();
    }

    /** What the marker measures (when the knowledge base has it) and what its stored direction generally means. */
    public static String explanation(Measurement m, AnswerLanguage language) {
        var entry = entry(m.canonicalCode());
        String about = entry.map(e -> text(e.about(), language)).orElse(null);
        return about == null ? direction(m, language) : about + " " + direction(m, language);
    }

    /**
     * The knowledge-base sentence for the stored direction: the entry's high/low text, or the generic localized
     * sentence when the knowledge base has none; within the range and no classification use fixed sentences.
     */
    public static String direction(Measurement m, AnswerLanguage language) {
        boolean arabic = language == AnswerLanguage.AR;
        String flag = m.storedFlag();
        if ("HIGH".equals(flag) || "LOW".equals(flag)) {
            boolean high = "HIGH".equals(flag);
            var specific = entry(m.canonicalCode()).map(e -> high ? e.high() : e.low()).map(t -> text(t, language));
            if (specific.isPresent()) return specific.get();
            return high ? (arabic ? HIGH_AR : HIGH_EN) : (arabic ? LOW_AR : LOW_EN);
        }
        if ("NORMAL".equals(flag)) return arabic ? NORMAL_AR : NORMAL_EN;
        return arabic ? UNCLASSIFIED_AR : UNCLASSIFIED_EN;
    }

    private static Optional<BiomarkerInsightEntry> entry(String code) {
        return code == null ? Optional.empty() : Holder.KNOWLEDGE.find(code);
    }

    private static String text(LocalizedText text, AnswerLanguage language) {
        if (text == null) return null;
        return language == AnswerLanguage.AR ? text.ar() : text.en();
    }
}
