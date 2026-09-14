package com.repocare.backend.report;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "repocare.medical-reports.extraction.google-document-ai")
public record GoogleDocumentAiOcrProperties(
        Boolean enabled,
        String projectId,
        String location,
        String processorId,
        String processorVersion
) {

    public GoogleDocumentAiOcrProperties {
        enabled = enabled != null && enabled;
        projectId = trimToNull(projectId);
        location = trimToNull(location);
        processorId = trimToNull(processorId);
        processorVersion = trimToNull(processorVersion);

        if (enabled) {
            requireNonBlank("project-id", projectId);
            requireNonBlank("location", location);
            requireNonBlank("processor-id", processorId);
            requireNonBlank("processor-version", processorVersion);
        }
    }

    public String endpoint() {
        return "%s-documentai.googleapis.com:443".formatted(location);
    }

    public String processorVersionName() {
        return "projects/%s/locations/%s/processors/%s/processorVersions/%s".formatted(
                projectId,
                location,
                processorId,
                processorVersion);
    }

    private static String trimToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private static void requireNonBlank(String propertyName, String value) {
        if (value == null) {
            throw new IllegalArgumentException(
                    "repocare.medical-reports.extraction.google-document-ai." + propertyName
                            + " is required when Google Document AI OCR is enabled.");
        }
    }
}
