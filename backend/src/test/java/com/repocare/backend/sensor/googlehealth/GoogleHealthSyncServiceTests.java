package com.repocare.backend.sensor.googlehealth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.repocare.backend.firebase.document.ProviderConnectionDocument;
import com.repocare.backend.firebase.document.ProviderConnectionDocument.MetricSyncState;
import com.repocare.backend.firebase.repository.SensorReadingWriteRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class GoogleHealthSyncServiceTests {

    private static final Instant NOW = Instant.parse("2026-11-12T10:00:00Z");
    private static final ObjectMapper JSON = new ObjectMapper();

    private final InMemoryProviderConnectionRepository connections = new InMemoryProviderConnectionRepository();
    private final InMemoryHealthDataRepositories.Samples samples = new InMemoryHealthDataRepositories.Samples();
    private final InMemoryHealthDataRepositories.Daily daily = new InMemoryHealthDataRepositories.Daily();
    private final InMemoryHealthDataRepositories.Sessions sessions = new InMemoryHealthDataRepositories.Sessions();
    private final GoogleHealthOAuthClient oauthClient = mock(GoogleHealthOAuthClient.class);
    private final GoogleHealthApiClient api = mock(GoogleHealthApiClient.class);
    private final SensorReadingWriteRepository sensorReadings = mock(SensorReadingWriteRepository.class);
    private final GoogleHealthTokenCipher cipher = GoogleHealthTestSupport.cipher();
    private Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

    private GoogleHealthSyncService service(GoogleHealthProperties properties) {
        GoogleHealthConnectionService connectionService =
                new GoogleHealthConnectionService(connections, oauthClient, cipher, clock);
        return new GoogleHealthSyncService(properties, connectionService, api, connections, samples, daily, sessions,
                new GoogleHealthLatestReadingsWriter(sensorReadings), clock);
    }

    private GoogleHealthSyncService service() {
        return service(GoogleHealthTestSupport.properties());
    }

    private void connect(List<String> scopes, Instant lastSyncAt) {
        connections.put(new ProviderConnectionDocument("uid-1", "GOOGLE_HEALTH", "CONNECTED", "health-1", null,
                scopes, cipher.encrypt("refresh", GoogleHealthOAuthService.refreshTokenAssociatedData("uid-1")),
                null, null, lastSyncAt, null, null, null, NOW, null, NOW, NOW));
        when(oauthClient.refresh("refresh")).thenReturn(new GoogleHealthOAuthClient.Tokens("access", null, 3599, ""));
    }

    @Test
    void firstSyncBackfillsStoresAllKindsAndCheckpointsEveryMetric() {
        connect(GoogleHealthScopes.REQUESTED, null);
        when(api.listDataPoints(eq("access"), eq("heart-rate"), anyString(), eq("google-wearables"), eq(false),
                anyInt(), any())).thenAnswer(invocation -> filterContains(invocation.getArgument(2), "2026-11-12")
                ? json("[{\"heartRate\":{\"sampleTime\":{\"physicalTime\":\"2026-11-12T09:30:00Z\"},\"beatsPerMinute\":\"66\"}}]")
                : List.of());
        when(api.dailyRollUp(eq("access"), eq("steps"), any(), any(), eq("google-wearables"), anyInt(), any()))
                .thenReturn(json("[{\"civilStartTime\":{\"date\":{\"year\":2026,\"month\":11,\"day\":11}},"
                        + "\"steps\":{\"countSum\":\"9100\"}}]"));
        when(api.listDataPoints(eq("access"), eq("sleep"), anyString(), isNull(), eq(true), eq(25), any()))
                .thenReturn(json("[{\"sleep\":{\"interval\":{\"startTime\":\"2026-11-11T21:00:00Z\","
                        + "\"endTime\":\"2026-11-12T05:00:00Z\"},\"summary\":{\"minutesAsleep\":\"420\"}}}]"));

        var response = service().sync("uid-1", GoogleHealthSyncService.Trigger.MANUAL);

        assertThat(response.result()).isEqualTo("SUCCESS");
        assertThat(response.pendingMetrics()).isEmpty();
        assertThat(response.syncedMetrics()).hasSize(GoogleHealthMetricCatalog.all().size());
        assertThat(samples.of("heart-rate")).singleElement()
                .satisfies(bucket -> assertThat(bucket.values()).containsExactly(66.0));
        assertThat(daily.of("steps")).singleElement().satisfies(document -> assertThat(document.value()).isEqualTo(9100.0));
        assertThat(sessions.sessions).hasSize(1);

        ProviderConnectionDocument stored = connections.find("uid-1", "GOOGLE_HEALTH").orElseThrow();
        assertThat(stored.lastSyncAt()).isEqualTo(NOW);
        assertThat(stored.lastSyncResult()).isEqualTo("SUCCESS");
        assertThat(stored.metrics().get("heart_rate_samples").availability()).isEqualTo("HAS_DATA");
        assertThat(stored.metrics().get("heart_rate_samples").syncedThrough()).isEqualTo(NOW);
        assertThat(stored.metrics().get("hrv_samples").availability()).isEqualTo("NO_DATA");
        assertThat(stored.metrics().get("steps").sourceFamily()).isEqualTo("google-wearables");
        // Samples backfill 7 days in whole UTC days: 8 daily chunks for heart rate.
        verify(api, times(8)).listDataPoints(eq("access"), eq("heart-rate"), anyString(), any(), anyBoolean(),
                anyInt(), any());
        // AI/Dashboard bridge is off by default: nothing written to sensorReadings.
        verifyNoInteractions(sensorReadings);
    }

    @Test
    void secondSyncResumesFromCheckpointWithLookbackAndIsIdempotent() {
        connect(GoogleHealthScopes.REQUESTED, null);
        when(api.listDataPoints(eq("access"), eq("heart-rate"), anyString(), any(), anyBoolean(), anyInt(), any()))
                .thenAnswer(invocation -> filterContains(invocation.getArgument(2), "2026-11-12")
                        ? json("[{\"heartRate\":{\"sampleTime\":{\"physicalTime\":\"2026-11-12T09:30:00Z\"},\"beatsPerMinute\":\"66\"}}]")
                        : List.of());
        service().sync("uid-1", GoogleHealthSyncService.Trigger.MANUAL);
        var firstBuckets = Map.copyOf(samples.buckets);

        clock = Clock.fixed(NOW.plus(Duration.ofHours(1)), ZoneOffset.UTC);
        service().sync("uid-1", GoogleHealthSyncService.Trigger.MANUAL);

        // Same data → same documents (deterministic IDs, rebuilt buckets, no duplicates).
        assertThat(samples.buckets.keySet()).isEqualTo(firstBuckets.keySet());
        assertThat(samples.of("heart-rate").get(0).values()).containsExactly(66.0);
        // Resumed window: checkpoint − 1 day lookback, floored to a UTC day → 2 chunks (Nov 11 and Nov 12).
        verify(api, times(8 + 2)).listDataPoints(eq("access"), eq("heart-rate"), anyString(), any(), anyBoolean(),
                anyInt(), any());
    }

    @Test
    void metricsWithoutGrantedScopeAreMarkedAndNeverRequested() {
        connect(List.of(GoogleHealthScopes.SLEEP), null);

        service().sync("uid-1", GoogleHealthSyncService.Trigger.MANUAL);

        Map<String, MetricSyncState> metrics = connections.find("uid-1", "GOOGLE_HEALTH").orElseThrow().metrics();
        assertThat(metrics.get("heart_rate_samples").availability()).isEqualTo("NOT_GRANTED");
        assertThat(metrics.get("steps").availability()).isEqualTo("NOT_GRANTED");
        assertThat(metrics.get("sleep_sessions").availability()).isEqualTo("NO_DATA");
        verify(api, never()).listDataPoints(anyString(), eq("heart-rate"), anyString(), any(), anyBoolean(), anyInt(),
                any());
        verify(api, never()).dailyRollUp(anyString(), anyString(), any(), any(), any(), anyInt(), any());
    }

    @Test
    void rejectedSourceFamilyFallsBackToAllSourcesWithOriginTags() {
        connect(GoogleHealthScopes.REQUESTED, null);
        when(api.listDataPoints(eq("access"), eq("oxygen-saturation"), anyString(), eq("google-wearables"),
                anyBoolean(), anyInt(), any())).thenThrow(new GoogleHealthApiException(400, "INVALID_ARGUMENT"));
        when(api.listDataPoints(eq("access"), eq("oxygen-saturation"), anyString(), isNull(), anyBoolean(), anyInt(),
                any())).thenReturn(List.of());

        var response = service().sync("uid-1", GoogleHealthSyncService.Trigger.MANUAL);

        assertThat(response.syncedMetrics()).contains("spo2_samples");
        assertThat(connections.find("uid-1", "GOOGLE_HEALTH").orElseThrow().metrics().get("spo2_samples").sourceFamily())
                .isEqualTo("all-sources");
    }

    @Test
    void permissionAndUnsupportedErrorsAreRecordedWithoutFailingOtherMetrics() {
        connect(GoogleHealthScopes.REQUESTED, null);
        when(api.listDataPoints(anyString(), eq("blood-glucose"), anyString(), any(), anyBoolean(), anyInt(), any()))
                .thenThrow(new GoogleHealthApiException(403, "PERMISSION_DENIED"));
        when(api.listDataPoints(anyString(), eq("core-body-temperature"), anyString(), any(), anyBoolean(), anyInt(),
                any())).thenThrow(new GoogleHealthApiException(400, "INVALID_ARGUMENT"));
        when(api.dailyRollUp(anyString(), eq("floors"), any(), any(), any(), anyInt(), any()))
                .thenThrow(new GoogleHealthApiException(503, "UNAVAILABLE"));

        var response = service().sync("uid-1", GoogleHealthSyncService.Trigger.MANUAL);

        Map<String, MetricSyncState> metrics = connections.find("uid-1", "GOOGLE_HEALTH").orElseThrow().metrics();
        assertThat(metrics.get("glucose_samples").availability()).isEqualTo("NOT_GRANTED");
        assertThat(metrics.get("core_temperature_samples").availability()).isEqualTo("UNSUPPORTED");
        assertThat(metrics.get("floors").availability()).isEqualTo("ERROR");
        assertThat(metrics.get("floors").lastError()).isEqualTo("UNAVAILABLE");
        assertThat(response.result()).isEqualTo("PARTIAL");
        assertThat(response.failedMetrics()).containsExactly("floors");
        assertThat(response.syncedMetrics()).contains("steps", "sleep_sessions");
    }

    @Test
    void timeBudgetStopsCleanlyAndLeavesPendingMetricsForTheNextSync() {
        connect(GoogleHealthScopes.REQUESTED, null);
        clock = new SteppingClock(NOW, Duration.ofSeconds(1));
        GoogleHealthProperties tight = withBudget(Duration.ofSeconds(10));

        var response = service(tight).sync("uid-1", GoogleHealthSyncService.Trigger.MANUAL);

        assertThat(response.result()).isEqualTo("PARTIAL");
        assertThat(response.pendingMetrics()).isNotEmpty();
        assertThat(connections.leaseOwners).isEmpty();
    }

    @Test
    void appOpenSyncIsSkippedWithinIntervalAndManualSyncIsThrottled() {
        connect(GoogleHealthScopes.REQUESTED, NOW.minusSeconds(30));

        var skipped = service().sync("uid-1", GoogleHealthSyncService.Trigger.APP_OPEN);

        assertThat(skipped.result()).isEqualTo("SKIPPED_RECENT");
        assertThatThrownBy(() -> service().sync("uid-1", GoogleHealthSyncService.Trigger.MANUAL))
                .isInstanceOfSatisfying(GoogleHealthThrottledException.class,
                        exception -> assertThat(exception.retryAfter()).isEqualTo(Duration.ofSeconds(30)));
        verifyNoInteractions(api);
    }

    @Test
    void concurrentSyncIsRejected() {
        connect(GoogleHealthScopes.REQUESTED, null);
        connections.acquireLease("uid-1", "GOOGLE_HEALTH", "other", NOW, NOW.plusSeconds(60));

        assertThatThrownBy(() -> service().sync("uid-1", GoogleHealthSyncService.Trigger.MANUAL))
                .isInstanceOf(GoogleHealthConflictException.class)
                .extracting("reason").isEqualTo("SYNC_IN_PROGRESS");
        verifyNoInteractions(api);
    }

    @Test
    void revokedGrantStopsSyncAndRequiresReconnect() {
        connect(GoogleHealthScopes.REQUESTED, null);
        when(oauthClient.refresh("refresh")).thenThrow(new GoogleHealthApiException(400, "invalid_grant"));

        assertThatThrownBy(() -> service().sync("uid-1", GoogleHealthSyncService.Trigger.MANUAL))
                .isInstanceOf(GoogleHealthConflictException.class)
                .extracting("reason").isEqualTo("NEEDS_REAUTH");
        assertThat(connections.find("uid-1", "GOOGLE_HEALTH").orElseThrow().status()).isEqualTo("NEEDS_REAUTH");
        assertThat(connections.leaseOwners).isEmpty();
    }

    @Test
    void notConnectedUsersCannotSync() {
        assertThatThrownBy(() -> service().sync("uid-1", GoogleHealthSyncService.Trigger.MANUAL))
                .isInstanceOf(GoogleHealthConflictException.class)
                .extracting("reason").isEqualTo("NOT_CONNECTED");
    }

    @Test
    @SuppressWarnings("unchecked")
    void latestReadingsAreWrittenToFixedIdsOnlyWhenEnabled() {
        connect(GoogleHealthScopes.REQUESTED, null);
        when(api.listDataPoints(eq("access"), eq("heart-rate"), anyString(), any(), anyBoolean(), anyInt(), any()))
                .thenAnswer(invocation -> filterContains(invocation.getArgument(2), "2026-11-12")
                        ? json("[{\"dataSource\":{\"device\":{\"formFactor\":\"WATCH\"}},\"heartRate\":{\"sampleTime\":"
                        + "{\"physicalTime\":\"2026-11-12T09:30:00Z\"},\"beatsPerMinute\":\"66\"}}]")
                        : List.of());

        service(withLatestReadings()).sync("uid-1", GoogleHealthSyncService.Trigger.MANUAL);

        var reading = ArgumentCaptor.forClass(com.repocare.backend.firebase.document.SensorReadingDocument.class);
        verify(sensorReadings).upsert(reading.capture(), any(Map.class));
        assertThat(reading.getValue().firestoreDocumentId()).isEqualTo("gh_uid-1_heartRate");
        assertThat(reading.getValue().value()).isEqualTo(66.0);
        assertThat(reading.getValue().quality()).isEqualTo("VALID");
    }

    private static boolean filterContains(Object filter, String text) {
        return filter instanceof String value && value.contains(">= \"" + text);
    }

    private static List<JsonNode> json(String array) {
        try {
            List<JsonNode> nodes = new ArrayList<>();
            JSON.readTree(array).forEach(nodes::add);
            return nodes;
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static GoogleHealthProperties withBudget(Duration budget) {
        GoogleHealthProperties base = GoogleHealthTestSupport.properties();
        return new GoogleHealthProperties(true, base.clientId(), base.clientSecret(), base.redirectUri(),
                base.appRedirectUri(), base.tokenKeys(), base.tokenActiveKeyId(), true, 30, 7, base.syncMinInterval(),
                base.manualSyncMinInterval(), budget, false, base.authorizationUri(), base.tokenUri(), base.revokeUri(),
                base.apiBaseUri(), base.stateTtl());
    }

    private static GoogleHealthProperties withLatestReadings() {
        GoogleHealthProperties base = GoogleHealthTestSupport.properties();
        return new GoogleHealthProperties(true, base.clientId(), base.clientSecret(), base.redirectUri(),
                base.appRedirectUri(), base.tokenKeys(), base.tokenActiveKeyId(), true, 30, 7, base.syncMinInterval(),
                base.manualSyncMinInterval(), base.syncTimeBudget(), true, base.authorizationUri(), base.tokenUri(),
                base.revokeUri(), base.apiBaseUri(), base.stateTtl());
    }

    /** Advances by a fixed step on every read, to exercise the time budget deterministically. */
    private static final class SteppingClock extends Clock {
        private Instant current;
        private final Duration step;

        SteppingClock(Instant start, Duration step) {
            this.current = start;
            this.step = step;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            Instant now = current;
            current = current.plus(step);
            return now;
        }
    }
}
