package com.repocare.backend.report;

import org.springframework.boot.autoconfigure.web.servlet.MultipartProperties;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.util.unit.DataSize;

@Component
class MedicalReportConfigurationValidator {

    MedicalReportConfigurationValidator(
            MedicalReportUploadProperties uploadProperties,
            MultipartProperties multipartProperties,
            GoogleDocumentAiOcrProperties documentAiProperties
    ) {
        validateMultipartLimit(
                "spring.servlet.multipart.max-file-size",
                multipartProperties.getMaxFileSize(),
                uploadProperties.maxFileSize());
        validateMultipartLimit(
                "spring.servlet.multipart.max-request-size",
                multipartProperties.getMaxRequestSize(),
                uploadProperties.maxFileSize());
        validateDocumentAiConfiguration(documentAiProperties);
    }

    private void validateMultipartLimit(String propertyName, DataSize multipartLimit, DataSize medicalReportLimit) {
        if (multipartLimit.toBytes() < medicalReportLimit.toBytes()) {
            throw new IllegalStateException(
                    propertyName + " must be greater than or equal to repocare.medical-reports.upload.max-file-size.");
        }
    }

    private void validateDocumentAiConfiguration(GoogleDocumentAiOcrProperties properties) {
        if (!properties.enabled()) {
            return;
        }
        validateNonBlank("repocare.medical-reports.extraction.google-document-ai.project-id", properties.projectId());
        validateNonBlank("repocare.medical-reports.extraction.google-document-ai.location", properties.location());
        validateNonBlank("repocare.medical-reports.extraction.google-document-ai.processor-id", properties.processorId());
        validateNonBlank("repocare.medical-reports.extraction.google-document-ai.processor-version", properties.processorVersion());
    }

    private void validateNonBlank(String propertyName, String value) {
        if (!StringUtils.hasText(value)) {
            throw new IllegalStateException(propertyName + " is required when Google Document AI OCR is enabled.");
        }
    }
}
