package com.repocare.backend.sensor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.repocare.backend.common.exception.InvalidFilterException;
import com.repocare.backend.firebase.document.HealthSampleBucketDocument;
import com.repocare.backend.firebase.repository.DailyMetricRepository;
import com.repocare.backend.firebase.repository.HealthSampleRepository;
import com.repocare.backend.firebase.repository.HealthSessionRepository;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;

class HealthDataReadServiceTests {

    private static final Instant NOW = Instant.parse("2026-11-12T10:00:00Z");
    private static final AuthenticatedFirebasePrincipal PRINCIPAL =
            new AuthenticatedFirebasePrincipal("uid-1", "user@example.com", "User", true);

    private final DailyMetricRepository daily = mock(DailyMetricRepository.class);
    private final HealthSampleRepository samples = mock(HealthSampleRepository.class);
    private final HealthSessionRepository sessions = mock(HealthSessionRepository.class);
    private final HealthDataReadService service =
            new HealthDataReadService(daily, samples, sessions, Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void rawSamplesAreScopedToCallerAndFilteredToTheRequestedRangeAndOrigin() {
        Instant bucketStart = Instant.parse("2026-11-12T08:00:00Z");
        when(samples.findBuckets(eq("uid-1"), eq("GOOGLE_HEALTH"), eq("heart-rate"), any(), any(), eq(false)))
                .thenReturn(List.of(new HealthSampleBucketDocument("id", "uid-1", "GOOGLE_HEALTH", "heart-rate", "bpm",
                        "MIXED", bucketStart, bucketStart.plusSeconds(3600), "PT1H", "+03:00", 1,
                        List.of(0L, 600L, 1200L), List.of(60.0, 65.0, 70.0), null,
                        List.of("WEARABLE", "PHONE", "WEARABLE"), 3, 60.0, 70.0, 65.0, null, null, NOW, 1)));

        var response = service.samples(PRINCIPAL, "heart-rate", bucketStart.plusSeconds(300),
                bucketStart.plusSeconds(3600), null, "wearable", null);

        assertThat(response.resolution()).isEqualTo("raw");
        assertThat(response.unit()).isEqualTo("bpm");
        assertThat(response.samples()).singleElement().satisfies(sample -> {
            assertThat(sample.time()).isEqualTo(bucketStart.plusSeconds(1200));
            assertThat(sample.value()).isEqualTo(70.0);
        });
    }

    @Test
    void summariesRequestOnlySummaryFields() {
        service.samples(PRINCIPAL, "heart-rate", NOW.minusSeconds(7 * 86400), NOW, "GOOGLE_HEALTH", null, "summary");

        verify(samples).findBuckets(eq("uid-1"), eq("GOOGLE_HEALTH"), eq("heart-rate"), any(), any(), eq(true));
    }

    @Test
    void rangesAreBounded() {
        assertThatThrownBy(() -> service.samples(PRINCIPAL, "heart-rate", NOW.minusSeconds(2 * 86400), NOW, null,
                null, "raw")).isInstanceOf(InvalidFilterException.class);
        assertThatThrownBy(() -> service.samples(PRINCIPAL, "heart-rate", NOW.minusSeconds(40L * 86400), NOW, null,
                null, "summary")).isInstanceOf(InvalidFilterException.class);
        assertThatThrownBy(() -> service.daily(PRINCIPAL, "steps", LocalDate.parse("2025-01-01"),
                LocalDate.parse("2026-11-12"), null, null)).isInstanceOf(InvalidFilterException.class);
        assertThatThrownBy(() -> service.sessions(PRINCIPAL, "SLEEP", NOW.minusSeconds(100L * 86400), NOW, null))
                .isInstanceOf(InvalidFilterException.class);
        verifyNoInteractions(samples, daily, sessions);
    }

    @Test
    void invalidParametersAreRejectedBeforeQuerying() {
        assertThatThrownBy(() -> service.daily(PRINCIPAL, null, null, null, null, null))
                .isInstanceOf(InvalidFilterException.class);
        assertThatThrownBy(() -> service.daily(PRINCIPAL, "steps;drop", null, null, null, null))
                .isInstanceOf(InvalidFilterException.class);
        assertThatThrownBy(() -> service.daily(PRINCIPAL, "steps", null, null, "OTHER_PROVIDER", null))
                .isInstanceOf(InvalidFilterException.class);
        assertThatThrownBy(() -> service.samples(PRINCIPAL, "heart-rate", null, null, null, "SATELLITE", null))
                .isInstanceOf(InvalidFilterException.class);
        assertThatThrownBy(() -> service.sessions(PRINCIPAL, "NAP", null, null, null))
                .isInstanceOf(InvalidFilterException.class);
        verifyNoInteractions(samples, daily, sessions);
    }

    @Test
    void dailyDefaultsToLastThirtyDaysForTheCaller() {
        service.daily(PRINCIPAL, "steps", null, null, null, null);

        verify(daily).find("uid-1", "GOOGLE_HEALTH", "steps", LocalDate.parse("2026-10-15"),
                LocalDate.parse("2026-11-13"));
    }

    @Test
    void sessionsAreScopedToCaller() {
        service.sessions(PRINCIPAL, "sleep", null, null, null);

        verify(sessions).find(eq("uid-1"), eq("GOOGLE_HEALTH"), eq("SLEEP"), any(), any());
        verify(samples, org.mockito.Mockito.never()).findBuckets(any(), any(), any(), any(), any(), anyBoolean());
    }
}
