package com.repocare.backend.report;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;

@ConfigurationProperties(prefix = "repocare.medical-reports.upload")
public record MedicalReportUploadProperties(DataSize maxFileSize) {

    public MedicalReportUploadProperties {
        if (maxFileSize == null) {
            maxFileSize = DataSize.ofMegabytes(5);
        }
    }
}
