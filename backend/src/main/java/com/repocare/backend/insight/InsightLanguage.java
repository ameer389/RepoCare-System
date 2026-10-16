package com.repocare.backend.insight;

import com.repocare.backend.insight.knowledge.LocalizedText;
import java.util.List;
import java.util.Locale;

public enum InsightLanguage {
    ENGLISH("en"),
    ARABIC("ar");

    private final String code;

    InsightLanguage(String code) {
        this.code = code;
    }

    public String code() {
        return code;
    }

    public String text(LocalizedText text) {
        return this == ARABIC ? text.ar() : text.en();
    }

    /**
     * Arabic when the highest-priority {@code Accept-Language} entry has primary language {@code ar}; English for
     * anything else, {@code *}, a missing header, or an invalid header.
     */
    public static InsightLanguage fromAcceptLanguage(String header) {
        if (header == null || header.isBlank()) {
            return ENGLISH;
        }
        List<Locale.LanguageRange> ranges;
        try {
            ranges = Locale.LanguageRange.parse(header);
        } catch (IllegalArgumentException exception) {
            return ENGLISH;
        }
        Locale.LanguageRange preferred = null;
        for (Locale.LanguageRange range : ranges) {
            if (range.getWeight() > 0 && (preferred == null || range.getWeight() > preferred.getWeight())) {
                preferred = range;
            }
        }
        if (preferred == null) {
            return ENGLISH;
        }
        String primary = preferred.getRange().split("-", 2)[0];
        return "ar".equalsIgnoreCase(primary) ? ARABIC : ENGLISH;
    }
}
