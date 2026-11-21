package com.repocare.backend.report.extraction;

import com.google.api.gax.core.FixedCredentialsProvider;
import com.google.cloud.documentai.v1.DocumentProcessorServiceClient;
import com.google.cloud.documentai.v1.DocumentProcessorServiceSettings;
import com.repocare.backend.config.FirebaseCredentialsLoader;
import com.repocare.backend.report.GoogleDocumentAiOcrProperties;
import java.io.IOException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;

@Configuration
@ConditionalOnProperty(
        prefix = "repocare.medical-reports.extraction.google-document-ai",
        name = "enabled",
        havingValue = "true")
class GoogleDocumentAiOcrConfig {

    @Bean(destroyMethod = "close")
    DocumentProcessorServiceClient documentProcessorServiceClient(
            GoogleDocumentAiOcrProperties properties,
            @Value("${repocare.firebase.credentials-path:}") String credentialsPath
    ) throws IOException {
        return DocumentProcessorServiceClient.create(documentProcessorServiceSettings(properties, credentialsPath));
    }

    DocumentProcessorServiceSettings documentProcessorServiceSettings(
            GoogleDocumentAiOcrProperties properties,
            String credentialsPath
    ) throws IOException {
        DocumentProcessorServiceSettings.Builder builder = DocumentProcessorServiceSettings.newBuilder()
                .setEndpoint(properties.endpoint());
        if (StringUtils.hasText(credentialsPath)) {
            // Same local credentials file as Firebase Admin; without it Document AI falls back to ADC from the OS environment.
            builder.setCredentialsProvider(FixedCredentialsProvider.create(
                    FirebaseCredentialsLoader.load(credentialsPath)));
        }
        return builder.build();
    }
}
