package com.repocare.backend.report.extraction;

import com.google.cloud.documentai.v1.DocumentProcessorServiceClient;
import com.google.cloud.documentai.v1.DocumentProcessorServiceSettings;
import com.repocare.backend.report.GoogleDocumentAiOcrProperties;
import java.io.IOException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConditionalOnProperty(
        prefix = "repocare.medical-reports.extraction.google-document-ai",
        name = "enabled",
        havingValue = "true")
class GoogleDocumentAiOcrConfig {

    @Bean(destroyMethod = "close")
    DocumentProcessorServiceClient documentProcessorServiceClient(
            GoogleDocumentAiOcrProperties properties
    ) throws IOException {
        return DocumentProcessorServiceClient.create(documentProcessorServiceSettings(properties));
    }

    DocumentProcessorServiceSettings documentProcessorServiceSettings(
            GoogleDocumentAiOcrProperties properties
    ) throws IOException {
        return DocumentProcessorServiceSettings.newBuilder()
                .setEndpoint(properties.endpoint())
                .build();
    }
}
