package com.repocare.backend.report.extraction;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;

@ConfigurationProperties(prefix = "repocare.medical-reports.extraction")
public record MedicalReportExtractionProperties(
        Integer minimumTrimmedCodePoints,
        Integer minimumAlphanumericCodePoints,
        Double minimumAlphanumericRatio,
        Double maximumInvalidControlCharacterRatio,
        Double maximumReplacementCharacterRatio,
        Integer maxPersistedRawTextUtf8Bytes,
        String extractionVersion,
        Integer maxPdfPages,
        Duration nativeExtractionTimeout,
        Duration ocrRequestTimeout
) {

    public static final int DEFAULT_MAX_PDF_PAGES = 20;
    public static final Duration DEFAULT_NATIVE_EXTRACTION_TIMEOUT = Duration.ofSeconds(60);
    public static final Duration DEFAULT_OCR_REQUEST_TIMEOUT = Duration.ofSeconds(120);

    @ConstructorBinding
    public MedicalReportExtractionProperties {
        minimumTrimmedCodePoints = minimumTrimmedCodePoints == null ? 40 : minimumTrimmedCodePoints;
        minimumAlphanumericCodePoints = minimumAlphanumericCodePoints == null ? 20 : minimumAlphanumericCodePoints;
        minimumAlphanumericRatio = minimumAlphanumericRatio == null ? 0.20 : minimumAlphanumericRatio;
        maximumInvalidControlCharacterRatio = maximumInvalidControlCharacterRatio == null ? 0.02 : maximumInvalidControlCharacterRatio;
        maximumReplacementCharacterRatio = maximumReplacementCharacterRatio == null ? 0.01 : maximumReplacementCharacterRatio;
        maxPersistedRawTextUtf8Bytes = maxPersistedRawTextUtf8Bytes == null ? 500_000 : maxPersistedRawTextUtf8Bytes;
        extractionVersion = extractionVersion == null || extractionVersion.isBlank() ? "medical-reports-extraction-v1" : extractionVersion;
        maxPdfPages = maxPdfPages == null ? DEFAULT_MAX_PDF_PAGES : maxPdfPages;
        nativeExtractionTimeout = nativeExtractionTimeout == null ? DEFAULT_NATIVE_EXTRACTION_TIMEOUT : nativeExtractionTimeout;
        ocrRequestTimeout = ocrRequestTimeout == null ? DEFAULT_OCR_REQUEST_TIMEOUT : ocrRequestTimeout;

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
        if (maxPdfPages < 1) {
            throw new IllegalArgumentException("Maximum PDF pages must be positive.");
        }
        if (nativeExtractionTimeout.isNegative() || nativeExtractionTimeout.isZero()) {
            throw new IllegalArgumentException("Native extraction timeout must be positive.");
        }
        if (ocrRequestTimeout.isNegative() || ocrRequestTimeout.isZero()) {
            throw new IllegalArgumentException("OCR request timeout must be positive.");
        }
    }

    /** Text-quality and persistence settings only; the processing limits keep their defaults. */
    public MedicalReportExtractionProperties(
            Integer minimumTrimmedCodePoints,
            Integer minimumAlphanumericCodePoints,
            Double minimumAlphanumericRatio,
            Double maximumInvalidControlCharacterRatio,
            Double maximumReplacementCharacterRatio,
            Integer maxPersistedRawTextUtf8Bytes,
            String extractionVersion
    ) {
        this(minimumTrimmedCodePoints, minimumAlphanumericCodePoints, minimumAlphanumericRatio,
                maximumInvalidControlCharacterRatio, maximumReplacementCharacterRatio, maxPersistedRawTextUtf8Bytes,
                extractionVersion, null, null, null);
    }
}
