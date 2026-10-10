package com.repocare.backend.healthsummary.evidence;

import java.util.List;
import java.util.Locale;

/** Known diabetes from Profile chronic conditions (decision D8). Never inferred from lab values. */
public final class KnownDiabetes {

    private static final List<String> TERMS = List.of("diabet", "سكري", "السكر");
    private static final List<String> EXCLUSIONS =
            List.of("prediabet", "pre-diabet", "insipidus", "مقدمات السكري", "ما قبل السكري");

    private KnownDiabetes() {
    }

    public static boolean isKnown(List<String> chronicConditions) {
        if (chronicConditions == null) {
            return false;
        }
        return chronicConditions.stream().anyMatch(KnownDiabetes::indicatesDiabetes);
    }

    private static boolean indicatesDiabetes(String condition) {
        if (condition == null || condition.isBlank()) {
            return false;
        }
        String normalized = condition.trim().toLowerCase(Locale.ROOT);
        return TERMS.stream().anyMatch(normalized::contains)
                && EXCLUSIONS.stream().noneMatch(normalized::contains);
    }
}
