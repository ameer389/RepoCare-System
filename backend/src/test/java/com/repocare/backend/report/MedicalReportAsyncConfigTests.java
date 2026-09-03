package com.repocare.backend.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.web.servlet.MultipartProperties;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.util.unit.DataSize;

class MedicalReportAsyncConfigTests {

    @Test
    void asyncPropertiesUseConfigurationDrivenPrototypeDefaults() {
        MedicalReportAsyncProperties properties = new MedicalReportAsyncProperties(null, null, null, null, null);

        assertThat(properties.corePoolSize()).isEqualTo(1);
        assertThat(properties.maxPoolSize()).isEqualTo(2);
        assertThat(properties.queueCapacity()).isEqualTo(10);
        assertThat(properties.staleProcessingThreshold()).isEqualTo(Duration.ofMinutes(30));
        assertThat(properties.shutdownWaitTimeout()).isEqualTo(Duration.ofSeconds(30));
    }

    @Test
    void medicalReportTaskExecutorUsesBoundedConfiguredValues() {
        MedicalReportAsyncProperties properties = new MedicalReportAsyncProperties(
                1,
                1,
                2,
                Duration.ofMinutes(5),
                Duration.ofSeconds(7));

        ThreadPoolTaskExecutor executor = new MedicalReportAsyncConfig().medicalReportTaskExecutor(properties);

        assertThat(executor.getCorePoolSize()).isEqualTo(1);
        assertThat(executor.getMaxPoolSize()).isEqualTo(1);
        assertThat(executor.getThreadNamePrefix()).isEqualTo("medical-report-");
        assertThat(executor.getThreadPoolExecutor().getQueue().remainingCapacity()).isEqualTo(2);
        assertThat(executor.getThreadPoolExecutor().getRejectedExecutionHandler())
                .isInstanceOf(java.util.concurrent.ThreadPoolExecutor.AbortPolicy.class);
        executor.shutdown();
    }

    @Test
    void multipartConfigurationMustNotBeSmallerThanMedicalReportLimit() {
        MultipartProperties multipartProperties = new MultipartProperties();
        multipartProperties.setMaxFileSize(DataSize.ofMegabytes(4));
        multipartProperties.setMaxRequestSize(DataSize.ofMegabytes(6));

        assertThatThrownBy(() -> new MedicalReportConfigurationValidator(
                new MedicalReportUploadProperties(DataSize.ofMegabytes(5)),
                multipartProperties))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("spring.servlet.multipart.max-file-size");

        multipartProperties.setMaxFileSize(DataSize.ofMegabytes(6));
        multipartProperties.setMaxRequestSize(DataSize.ofMegabytes(4));

        assertThatThrownBy(() -> new MedicalReportConfigurationValidator(
                new MedicalReportUploadProperties(DataSize.ofMegabytes(5)),
                multipartProperties))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("spring.servlet.multipart.max-request-size");
    }

    @Test
    void multipartConfigurationAcceptsLimitsAtLeastMedicalReportLimit() {
        MultipartProperties multipartProperties = new MultipartProperties();
        multipartProperties.setMaxFileSize(DataSize.ofMegabytes(5));
        multipartProperties.setMaxRequestSize(DataSize.ofMegabytes(5));

        new MedicalReportConfigurationValidator(
                new MedicalReportUploadProperties(DataSize.ofMegabytes(5)),
                multipartProperties);
    }
}
