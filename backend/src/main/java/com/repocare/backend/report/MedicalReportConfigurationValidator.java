package com.repocare.backend.report;

import org.springframework.boot.autoconfigure.web.servlet.MultipartProperties;
import org.springframework.stereotype.Component;
import org.springframework.util.unit.DataSize;

@Component
class MedicalReportConfigurationValidator {

    MedicalReportConfigurationValidator(
            MedicalReportUploadProperties uploadProperties,
            MultipartProperties multipartProperties
    ) {
        validateMultipartLimit(
                "spring.servlet.multipart.max-file-size",
                multipartProperties.getMaxFileSize(),
                uploadProperties.maxFileSize());
        validateMultipartLimit(
                "spring.servlet.multipart.max-request-size",
                multipartProperties.getMaxRequestSize(),
                uploadProperties.maxFileSize());
    }

    private void validateMultipartLimit(String propertyName, DataSize multipartLimit, DataSize medicalReportLimit) {
        if (multipartLimit.toBytes() < medicalReportLimit.toBytes()) {
            throw new IllegalStateException(
                    propertyName + " must be greater than or equal to repocare.medical-reports.upload.max-file-size.");
        }
    }
}
