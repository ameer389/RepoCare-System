package com.repocare.backend.report.extraction;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "repocare.medical-reports.extraction")
public record MedicalReportExtractionProperties(
        Integer minimumTrimmedCodePoints,
        Integer minimumAlphanumericCodePoints,
        Double minimumAlphanumericRatio,
        Double maximumInvalidControlCharacterRatio,
        Double maximumReplacementCharacterRatio,
        Integer maxPersistedRawTextUtf8Bytes,
        String extractionVersion
) {

    public MedicalReportExtractionProperties {
        minimumTrimmedCodePoints = minimumTrimmedCodePoints == null ? 40 : minimumTrimmedCodePoints;
        minimumAlphanumericCodePoints = minimumAlphanumericCodePoints == null ? 20 : minimumAlphanumericCodePoints;
        minimumAlphanumericRatio = minimumAlphanumericRatio == null ? 0.20 : minimumAlphanumericRatio;
        maximumInvalidControlCharacterRatio = maximumInvalidControlCharacterRatio == null ? 0.02 : maximumInvalidControlCharacterRatio;
        maximumReplacementCharacterRatio = maximumReplacementCharacterRatio == null ? 0.01 : maximumReplacementCharacterRatio;
        maxPersistedRawTextUtf8Bytes = maxPersistedRawTextUtf8Bytes == null ? 500_000 : maxPersistedRawTextUtf8Bytes;
        extractionVersion = extractionVersion == null || extractionVersion.isBlank() ? "medical-reports-extraction-v1" : extractionVersion;

        if (minimumTrimmedCodePoints < 1) {
            throw new IllegalArgumentException("Minimum trimmed code points must be positive.");
        }
        if (minimumAlphanumericCodePoints < 1) {
            throw new IllegalArgumentException("Minimum alphanumeric code points must be positive.");
        }
        if (minimumAlphanumericRatio < 0 || minimumAlphanumericRatio > 1) {
            throw new IllegalArgumentException("Minimum alphanumeric ratio must be between 0 and 1.");
        }
        if (maximumInvalidControlCharacterRatio < 0 || maximumInvalidControlCharacterRatio > 1) {
            throw new IllegalArgumentException("Maximum invalid control-character ratio must be between 0 and 1.");
        }
        if (maximumReplacementCharacterRatio < 0 || maximumReplacementCharacterRatio > 1) {
            throw new IllegalArgumentException("Maximum replacement-character ratio must be between 0 and 1.");
        }
        if (maxPersistedRawTextUtf8Bytes < 1) {
            throw new IllegalArgumentException("Maximum persisted raw text size must be positive.");
        }
    }
}
