package com.repocare.backend.common.time;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

public final class RepoCareTime {

    public static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Riyadh");

    private RepoCareTime() {
    }

    public static LocalDate today(Clock clock) {
        return LocalDate.ofInstant(clock.instant(), BUSINESS_ZONE);
    }

    /**
     * A Medical Report's effective date, shared by Health Summary and Trends: {@code reportDate}, else the
     * Asia/Riyadh calendar date of {@code uploadedAt}; null when neither exists.
     */
    public static LocalDate reportEffectiveDate(LocalDate reportDate, Instant uploadedAt) {
        if (reportDate != null) {
            return reportDate;
        }
        return uploadedAt == null ? null : LocalDate.ofInstant(uploadedAt, BUSINESS_ZONE);
    }
}
