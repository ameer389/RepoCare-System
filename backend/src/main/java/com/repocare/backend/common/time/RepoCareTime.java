package com.repocare.backend.common.time;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;

public final class RepoCareTime {

    public static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Riyadh");

    private RepoCareTime() {
    }

    public static LocalDate today(Clock clock) {
        return LocalDate.ofInstant(clock.instant(), BUSINESS_ZONE);
    }
}
