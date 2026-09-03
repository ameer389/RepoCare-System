package com.repocare.backend.report.extraction;

import org.springframework.stereotype.Component;

@Component
public class NativeTextQualityGate {

    private static final int REPLACEMENT_CHARACTER = 0xFFFD;

    private final MedicalReportExtractionProperties properties;

    public NativeTextQualityGate(MedicalReportExtractionProperties properties) {
        this.properties = properties;
    }

    public boolean isUsable(String text) {
        if (text == null || text.isBlank()) {
            return false;
        }

        String trimmed = text.trim();
        int trimmedCodePoints = trimmed.codePointCount(0, trimmed.length());
        if (trimmedCodePoints < properties.minimumTrimmedCodePoints()) {
            return false;
        }

        int nonWhitespace = 0;
        int alphanumeric = 0;
        int invalidControls = 0;
        int replacements = 0;

        for (int offset = 0; offset < text.length(); ) {
            int codePoint = text.codePointAt(offset);
            offset += Character.charCount(codePoint);

            if (!Character.isWhitespace(codePoint)) {
                nonWhitespace++;
            }
            if (Character.isLetterOrDigit(codePoint)) {
                alphanumeric++;
            }
            if (isInvalidControlCharacter(codePoint)) {
                invalidControls++;
            }
            if (codePoint == REPLACEMENT_CHARACTER) {
                replacements++;
            }
        }

        if (alphanumeric < properties.minimumAlphanumericCodePoints()) {
            return false;
        }
        if (nonWhitespace == 0) {
            return false;
        }

        return ratio(alphanumeric, nonWhitespace) >= properties.minimumAlphanumericRatio()
                && ratio(invalidControls, nonWhitespace) <= properties.maximumInvalidControlCharacterRatio()
                && ratio(replacements, nonWhitespace) <= properties.maximumReplacementCharacterRatio();
    }

    private boolean isInvalidControlCharacter(int codePoint) {
        return Character.isISOControl(codePoint)
                && codePoint != '\r'
                && codePoint != '\n'
                && codePoint != '\t';
    }

    private double ratio(int numerator, int denominator) {
        return denominator == 0 ? 0 : (double) numerator / denominator;
    }
}
