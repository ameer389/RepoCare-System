package com.repocare.backend.insight;

/**
 * Arabic count of results («نتيجة») with number agreement. A report has at most 61 results.
 */
final class ArabicResultCount {

    private ArabicResultCount() {
    }

    static String format(int count) {
        if (count < 1) {
            throw new IllegalArgumentException("Arabic result count must be at least 1.");
        }
        if (count == 1) {
            return "نتيجة واحدة";
        }
        if (count == 2) {
            return "نتيجتان";
        }
        if (count <= 10) {
            return count + " نتائج";
        }
        return count + " نتيجة";
    }
}
