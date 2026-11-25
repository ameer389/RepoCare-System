package com.repocare.backend.report.extraction;

import com.google.api.gax.core.FixedCredentialsProvider;
import com.google.cloud.documentai.v1.DocumentProcessorServiceClient;
import com.google.cloud.documentai.v1.DocumentProcessorServiceSettings;
import com.repocare.backend.config.FirebaseCredentialsLoader;
import com.repocare.backend.report.GoogleDocumentAiOcrProperties;
import com.google.api.gax.retrying.RetrySettings;
import java.io.IOException;
import java.time.Duration;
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
            MedicalReportExtractionProperties extractionProperties,
            @Value("${repocare.firebase.credentials-path:}") String credentialsPath
    ) throws IOException {
        return DocumentProcessorServiceClient.create(documentProcessorServiceSettings(
                properties, credentialsPath, extractionProperties.ocrRequestTimeout()));
    }

    DocumentProcessorServiceSettings documentProcessorServiceSettings(
            GoogleDocumentAiOcrProperties properties,
            String credentialsPath,
            Duration requestTimeout
    ) throws IOException {
        DocumentProcessorServiceSettings.Builder builder = DocumentProcessorServiceSettings.newBuilder()
                .setEndpoint(properties.endpoint());
        // One OCR request, including the client library's own retries, never takes longer than requestTimeout
        // (shared/domain/medical-reports.md, Asynchronous Processing). Each single RPC is capped at the same value.
        RetrySettings retrySettings = builder.processDocumentSettings().getRetrySettings();
        builder.processDocumentSettings().setRetrySettings(retrySettings.toBuilder()
                .setTotalTimeoutDuration(requestTimeout)
                .setInitialRpcTimeoutDuration(min(retrySettings.getInitialRpcTimeoutDuration(), requestTimeout))
                .setMaxRpcTimeoutDuration(min(retrySettings.getMaxRpcTimeoutDuration(), requestTimeout))
                .build());
        if (StringUtils.hasText(credentialsPath)) {
            // Same local credentials file as Firebase Admin; without it Document AI falls back to ADC from the OS environment.
            builder.setCredentialsProvider(FixedCredentialsProvider.create(
                    FirebaseCredentialsLoader.load(credentialsPath)));
        }
        return builder.build();
    }

    private static Duration min(Duration configured, Duration limit) {
        return configured == null || configured.isZero() || configured.compareTo(limit) > 0 ? limit : configured;
    }
}
