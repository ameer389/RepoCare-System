package com.repocare.backend.report;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;

@ConfigurationProperties(prefix = "repocare.medical-reports.async")
public record MedicalReportAsyncProperties(
        Integer corePoolSize,
        Integer maxPoolSize,
        Integer queueCapacity,
        Duration staleProcessingThreshold,
        Duration shutdownWaitTimeout,
        Duration staleRecoveryInterval
) {

    @ConstructorBinding
    public MedicalReportAsyncProperties {
        corePoolSize = corePoolSize == null ? 1 : corePoolSize;
        maxPoolSize = maxPoolSize == null ? 2 : maxPoolSize;
        queueCapacity = queueCapacity == null ? 10 : queueCapacity;
        staleProcessingThreshold = staleProcessingThreshold == null ? Duration.ofMinutes(30) : staleProcessingThreshold;
        shutdownWaitTimeout = shutdownWaitTimeout == null ? Duration.ofSeconds(30) : shutdownWaitTimeout;
        staleRecoveryInterval = staleRecoveryInterval == null ? Duration.ofMinutes(10) : staleRecoveryInterval;

        if (corePoolSize < 1) {
            throw new IllegalArgumentException("Medical Reports async core pool size must be at least 1.");
        }
        if (maxPoolSize < corePoolSize) {
            throw new IllegalArgumentException("Medical Reports async max pool size must be greater than or equal to core pool size.");
        }
        if (queueCapacity < 0) {
            throw new IllegalArgumentException("Medical Reports async queue capacity must not be negative.");
        }
        if (staleProcessingThreshold.isNegative() || staleProcessingThreshold.isZero()) {
            throw new IllegalArgumentException("Medical Reports stale processing threshold must be positive.");
        }
        if (shutdownWaitTimeout.isNegative()) {
            throw new IllegalArgumentException("Medical Reports shutdown wait timeout must not be negative.");
        }
        if (staleRecoveryInterval.isNegative() || staleRecoveryInterval.isZero()) {
            throw new IllegalArgumentException("Medical Reports stale recovery interval must be positive.");
        }
    }

    /** Test convenience: the recovery interval keeps its default. */
    public MedicalReportAsyncProperties(
            Integer corePoolSize,
            Integer maxPoolSize,
            Integer queueCapacity,
            Duration staleProcessingThreshold,
            Duration shutdownWaitTimeout
    ) {
        this(corePoolSize, maxPoolSize, queueCapacity, staleProcessingThreshold, shutdownWaitTimeout, null);
    }
}
