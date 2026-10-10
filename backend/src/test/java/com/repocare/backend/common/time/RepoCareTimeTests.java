package com.repocare.backend.common.time;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class RepoCareTimeTests {

    @Test
    void businessZoneIsAsiaRiyadh() {
        assertThat(RepoCareTime.BUSINESS_ZONE).isEqualTo(ZoneId.of("Asia/Riyadh"));
    }

    @Test
    void todayStaysOnSameDayOneSecondBeforeRiyadhMidnight() {
        Clock clock = Clock.fixed(Instant.parse("2026-10-10T20:59:59Z"), ZoneOffset.UTC);

        assertThat(RepoCareTime.today(clock)).isEqualTo(LocalDate.of(2026, 10, 10));
    }

    @Test
    void todayMovesToNextDayAtRiyadhMidnight() {
        Clock clock = Clock.fixed(Instant.parse("2026-10-10T21:00:00Z"), ZoneOffset.UTC);

        assertThat(RepoCareTime.today(clock)).isEqualTo(LocalDate.of(2026, 10, 11));
    }

    @Test
    void todayIgnoresClockZone() {
        Clock clock = Clock.fixed(Instant.parse("2026-10-10T21:00:00Z"), ZoneOffset.ofHours(-10));

        assertThat(RepoCareTime.today(clock)).isEqualTo(LocalDate.of(2026, 10, 11));
    }
}
