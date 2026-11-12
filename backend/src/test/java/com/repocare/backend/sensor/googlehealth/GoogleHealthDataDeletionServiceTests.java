package com.repocare.backend.sensor.googlehealth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.repocare.backend.firebase.document.DailyMetricDocument;
import com.repocare.backend.firebase.document.HealthSessionDocument;
import com.repocare.backend.firebase.document.ProviderConnectionDocument;
import com.repocare.backend.firebase.document.ProviderConnectionDocument.MetricSyncState;
import com.repocare.backend.firebase.repository.SensorReadingWriteRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class GoogleHealthDataDeletionServiceTests {

    private static final Instant NOW = Instant.parse("2026-11-12T10:00:00Z");

    private final InMemoryProviderConnectionRepository connections = new InMemoryProviderConnectionRepository();
    private final InMemoryHealthDataRepositories.Samples samples = new InMemoryHealthDataRepositories.Samples();
    private final InMemoryHealthDataRepositories.Daily daily = new InMemoryHealthDataRepositories.Daily();
    private final InMemoryHealthDataRepositories.Sessions sessions = new InMemoryHealthDataRepositories.Sessions();
    private final SensorReadingWriteRepository sensorReadings = mock(SensorReadingWriteRepository.class);

    private GoogleHealthDataDeletionService service(Clock clock) {
        return new GoogleHealthDataDeletionService(GoogleHealthTestSupport.properties(), connections, samples, daily,
                sessions, new GoogleHealthLatestReadingsWriter(sensorReadings), clock);
    }

    @Test
    void deletesOnlyThisUsersGoogleHealthDataAndResetsCheckpoints() {
        connections.put(new ProviderConnectionDocument("uid-1", "GOOGLE_HEALTH", "DISCONNECTED", null, null, null,
                null, null, Map.of("steps", new MetricSyncState("HAS_DATA", null, NOW, NOW, NOW, null, 1L)), NOW, null,
                null, null, NOW, NOW, NOW, NOW));
        daily.upsertAll(List.of(
                dailyDoc("uid-1", "GOOGLE_HEALTH", "2026-11-10"),
                dailyDoc("uid-1", "GOOGLE_HEALTH", "2026-11-11"),
                dailyDoc("uid-1", "REPOCARE_BAND", "2026-11-11"),
                dailyDoc("uid-2", "GOOGLE_HEALTH", "2026-11-11")));
        sessions.replaceSessions("uid-1", "GOOGLE_HEALTH", "SLEEP", NOW.minusSeconds(86400), NOW,
                List.of(session("uid-1")));

        var result = service(Clock.fixed(NOW, ZoneOffset.UTC)).deleteStoredData("uid-1");

        assertThat(result.status()).isEqualTo("DONE");
        assertThat(result.deletedDocuments()).isEqualTo(3);
        assertThat(daily.metrics.values()).extracting(DailyMetricDocument::uid, DailyMetricDocument::source)
                .containsExactlyInAnyOrder(
                        org.assertj.core.groups.Tuple.tuple("uid-1", "REPOCARE_BAND"),
                        org.assertj.core.groups.Tuple.tuple("uid-2", "GOOGLE_HEALTH"));
        assertThat(sessions.sessions).isEmpty();
        verify(sensorReadings).deleteByIds("uid-1", List.of("gh_uid-1_heartRate", "gh_uid-1_spo2"));
        ProviderConnectionDocument stored = connections.find("uid-1", "GOOGLE_HEALTH").orElseThrow();
        assertThat(stored.metrics()).isEmpty();
        assertThat(stored.dataDeletion().status()).isEqualTo("DONE");
        assertThat(stored.status()).isEqualTo("DISCONNECTED");
        assertThat(connections.leaseOwners).isEmpty();
    }

    @Test
    void worksWithoutAnyConnectionRecord() {
        var result = service(Clock.fixed(NOW, ZoneOffset.UTC)).deleteStoredData("uid-1");

        assertThat(result.status()).isEqualTo("DONE");
        assertThat(result.deletedDocuments()).isZero();
    }

    @Test
    void reportsRunningWhenTheTimeBudgetIsReachedAndContinuesOnTheNextCall() {
        daily.upsertAll(List.of(dailyDoc("uid-1", "GOOGLE_HEALTH", "2026-11-10")));
        Clock pastBudget = new Clock() {
            private Instant current = NOW;

            @Override
            public java.time.ZoneId getZone() {
                return ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(java.time.ZoneId zone) {
                return this;
            }

            @Override
            public Instant instant() {
                Instant now = current;
                current = current.plus(Duration.ofSeconds(30));
                return now;
            }
        };

        assertThat(service(pastBudget).deleteStoredData("uid-1").status()).isEqualTo("RUNNING");
        assertThat(daily.metrics).hasSize(1);

        var finished = service(Clock.fixed(NOW.plusSeconds(120), ZoneOffset.UTC)).deleteStoredData("uid-1");
        assertThat(finished.status()).isEqualTo("DONE");
        assertThat(finished.requestedAt()).isEqualTo(NOW);
        assertThat(daily.metrics).isEmpty();
    }

    @Test
    void refusesToRunDuringASync() {
        connections.acquireLease("uid-1", "GOOGLE_HEALTH", "sync", NOW, NOW.plusSeconds(60));

        assertThatThrownBy(() -> service(Clock.fixed(NOW, ZoneOffset.UTC)).deleteStoredData("uid-1"))
                .isInstanceOf(GoogleHealthConflictException.class)
                .extracting("reason").isEqualTo("SYNC_IN_PROGRESS");
    }

    private static DailyMetricDocument dailyDoc(String uid, String source, String date) {
        return new DailyMetricDocument(uid + "_" + source + "_steps_" + date, uid, source, "steps",
                LocalDate.parse(date), null, "WEARABLE", 100.0, "count", null, null, false, NOW, 1);
    }

    private static HealthSessionDocument session(String uid) {
        return new HealthSessionDocument(uid + "_GOOGLE_HEALTH_SLEEP_1", uid, "GOOGLE_HEALTH", "SLEEP", null,
                "WEARABLE", NOW.minusSeconds(30000), NOW.minusSeconds(1000), null, 480.0, null, null, null, null, null,
                NOW, 1);
    }
}
