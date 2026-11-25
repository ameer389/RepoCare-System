package com.repocare.backend.report.extraction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.google.cloud.documentai.v1.DocumentProcessorServiceClient;
import com.repocare.backend.report.GoogleDocumentAiOcrProperties;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

class GoogleDocumentAiOcrConfigTests {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(GoogleDocumentAiProviderTestConfig.class);

    @Test
    void settingsUseLocationDerivedRegionalEndpoint() throws Exception {
        GoogleDocumentAiOcrProperties properties = new GoogleDocumentAiOcrProperties(
                true,
                "repocare-dev",
                "eu",
                "c67336aa0d48cff5",
                "pretrained-ocr-v2.1-2024-08-07");

        assertThat(new GoogleDocumentAiOcrConfig()
                .documentProcessorServiceSettings(properties, "", java.time.Duration.ofSeconds(120))
                .getEndpoint())
                .isEqualTo("eu-documentai.googleapis.com:443");
    }

    @Test
    void enabledProviderBeanBindsConfigurationAndUsesManagedClientBean() {
        contextRunner
                .withPropertyValues(
                        "repocare.medical-reports.extraction.google-document-ai.enabled=true",
                        "repocare.medical-reports.extraction.google-document-ai.project-id=repocare-dev",
                        "repocare.medical-reports.extraction.google-document-ai.location=eu",
                        "repocare.medical-reports.extraction.google-document-ai.processor-id=c67336aa0d48cff5",
                        "repocare.medical-reports.extraction.google-document-ai.processor-version=pretrained-ocr-v2.1-2024-08-07")
                .run(context -> {
                    assertThat(context).hasSingleBean(DocumentProcessorServiceClient.class);
                    assertThat(context).hasSingleBean(GoogleDocumentAiOcrProvider.class);
                    assertThat(context.getBean(GoogleDocumentAiOcrProperties.class).endpoint())
                            .isEqualTo("eu-documentai.googleapis.com:443");
                });
    }

    @Configuration
    @EnableConfigurationProperties(GoogleDocumentAiOcrProperties.class)
    @Import(GoogleDocumentAiOcrProvider.class)
    static class GoogleDocumentAiProviderTestConfig {

        @Bean
        DocumentProcessorServiceClient documentProcessorServiceClient() {
            return mock(DocumentProcessorServiceClient.class);
        }
    }
}
