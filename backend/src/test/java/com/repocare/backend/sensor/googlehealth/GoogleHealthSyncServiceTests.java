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
        connect(scopes, lastSyncAt, null);
    }

    private void connect(List<String> scopes, Instant lastSyncAt, Map<String, MetricSyncState> metrics) {
        connections.put(new ProviderConnectionDocument("uid-1", "GOOGLE_HEALTH", "CONNECTED", "health-1", null,
                scopes, cipher.encrypt("refresh", GoogleHealthOAuthService.refreshTokenAssociatedData("uid-1")),
                null, metrics, lastSyncAt, null, null, null, NOW, null, NOW, NOW));
        when(oauthClient.refresh("refresh")).thenReturn(new GoogleHealthOAuthClient.Tokens("access", null, 3599, ""));
    }

    @Test
    void firstSyncBackfillsStoresAllKindsAndCheckpointsEveryMetric() {
        connect(GoogleHealthScopes.REQUESTED, null);
        when(api.listDataPoints(eq("access"), eq("heart-rate"), anyString(), eq("google-wearables"), eq(false),
                anyInt(), any())).thenAnswer(invocation -> filterContains(invocation.getArgument(2), "2026-11-12T06")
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
        // Heart rate (hourly buckets) uses 6-hour chunks: Nov 5 06:00 (7 days, aligned) to Nov 12 10:00 = 29 chunks.
        verify(api, times(29)).listDataPoints(eq("access"), eq("heart-rate"), anyString(), any(), anyBoolean(),
                anyInt(), any());
        // AI/Dashboard bridge is off by default: nothing written to sensorReadings.
        verifyNoInteractions(sensorReadings);
    }

    @Test
    void secondSyncResumesFromCheckpointWithLookbackAndIsIdempotent() {
        connect(GoogleHealthScopes.REQUESTED, null);
        when(api.listDataPoints(eq("access"), eq("heart-rate"), anyString(), any(), anyBoolean(), anyInt(), any()))
                .thenAnswer(invocation -> filterContains(invocation.getArgument(2), "2026-11-12T06")
                        ? json("[{\"heartRate\":{\"sampleTime\":{\"physicalTime\":\"2026-11-12T09:30:00Z\"},\"beatsPerMinute\":\"66\"}}]")
                        : List.of());
        service().sync("uid-1", GoogleHealthSyncService.Trigger.MANUAL);
        var firstBuckets = Map.copyOf(samples.buckets);

        clock = Clock.fixed(NOW.plus(Duration.ofHours(1)), ZoneOffset.UTC);
        service().sync("uid-1", GoogleHealthSyncService.Trigger.MANUAL);

        // Same data → same documents (deterministic IDs, rebuilt buckets, no duplicates).
        assertThat(samples.buckets.keySet()).isEqualTo(firstBuckets.keySet());
        assertThat(samples.of("heart-rate").get(0).values()).containsExactly(66.0);
        // Resumed: only the partial chunk at the checkpoint (06:00-11:00) is read again; nothing is due for
        // reconciliation yet, so history is not re-read.
        verify(api, times(29 + 1)).listDataPoints(eq("access"), eq("heart-rate"), anyString(), any(), anyBoolean(),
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

    /** Filter prefixes verified against the live Google Health API (2026-11-12). */
    @Test
    void filtersUseSnakeCaseDataTypesAcceptedByTheLiveApi() {
        connect(GoogleHealthScopes.REQUESTED, null);

        service().sync("uid-1", GoogleHealthSyncService.Trigger.MANUAL);

        assertThat(filtersFor("heart-rate")).first().asString()
                .startsWith("heart_rate.sample_time.physical_time >= \"2026-11-05T06:00:00Z\" AND ")
                .contains(" < \"2026-11-05T12:00:00Z\"");
        assertThat(filtersFor("heart-rate-variability")).first().asString()
                .startsWith("heart_rate_variability.sample_time.physical_time >= ");
        assertThat(filtersFor("oxygen-saturation")).first().asString()
                .startsWith("oxygen_saturation.sample_time.physical_time >= ");
        assertThat(filtersFor("daily-resting-heart-rate")).first().asString()
                .startsWith("daily_resting_heart_rate.date >= ");
        assertThat(filtersFor("daily-sleep-temperature-derivations")).first().asString()
                .startsWith("daily_sleep_temperature_derivations.date >= ");
        assertThat(filtersFor("body-fat")).first().asString().startsWith("body_fat.sample_time.physical_time >= ");
        assertThat(filtersFor("steps")).first().asString().startsWith("steps.interval.start_time >= ");
        assertThat(filtersFor("sleep")).first().asString().startsWith("sleep.interval.end_time >= ");
        // Exercise accepts only civil start times (local, no offset), widened to whole local days.
        assertThat(filtersFor("exercise")).containsExactly("exercise.interval.civil_start_time >= "
                + "\"2026-10-12T00:00:00\" AND exercise.interval.civil_start_time < \"2026-11-14T00:00:00\"");
        // No filter uses the camelCase union field, which the live API rejects.
        GoogleHealthMetricCatalog.all().forEach(metric -> assertThat(metric.filterField()).matches("[a-z0-9_]+"));
    }

    @Test
    void rejectedFilterIsAFailureNotUnsupportedAndKeepsTheWearablesFamily() {
        connect(GoogleHealthScopes.REQUESTED, null);
        when(api.listDataPoints(eq("access"), eq("heart-rate"), anyString(), eq("google-wearables"), anyBoolean(),
                anyInt(), any())).thenThrow(new GoogleHealthApiException(400, "INVALID_DATA_POINT_FILTER"));

        var response = service().sync("uid-1", GoogleHealthSyncService.Trigger.MANUAL);

        MetricSyncState state = connections.find("uid-1", "GOOGLE_HEALTH").orElseThrow().metrics()
                .get("heart_rate_samples");
        assertThat(state.availability()).isEqualTo("ERROR");
        assertThat(state.lastError()).isEqualTo("INVALID_DATA_POINT_FILTER");
        assertThat(state.sourceFamily()).isEqualTo("google-wearables");
        assertThat(response.failedMetrics()).contains("heart_rate_samples");
        // A filter error is our bug: it must not trigger the all-sources fallback.
        verify(api, never()).listDataPoints(anyString(), eq("heart-rate"), anyString(), isNull(), anyBoolean(),
                anyInt(), any());
    }

    @Test
    void metricsWronglyMarkedUnsupportedByAFilterErrorAreRetriedWithWearablesFamily() {
        Instant hourAgo = NOW.minus(Duration.ofHours(1));
        connect(GoogleHealthScopes.REQUESTED, null, Map.of(
                // State left by the camelCase-filter bug: UNSUPPORTED (7-day back-off) and forced to all sources.
                "heart_rate_samples", new MetricSyncState("UNSUPPORTED", "all-sources", null, hourAgo, null,
                        "INVALID_DATA_POINT_FILTER", 0L),
                // A genuine unsupported answer keeps its back-off.
                "core_temperature_samples", new MetricSyncState("UNSUPPORTED", null, null, hourAgo, null,
                        "INVALID_ARGUMENT", 0L)));
        when(api.listDataPoints(eq("access"), eq("heart-rate"), anyString(), eq("google-wearables"), eq(false),
                anyInt(), any())).thenAnswer(invocation -> filterContains(invocation.getArgument(2), "2026-11-12T06")
                ? json("[{\"dataSource\":{\"recordingMethod\":\"PASSIVELY_MEASURED\",\"device\":{\"displayName\":"
                        + "\"Fitbit Air\"},\"platform\":\"FITBIT\"},\"heartRate\":{\"sampleTime\":{\"physicalTime\":"
                        + "\"2026-11-12T09:30:00Z\",\"utcOffset\":\"10800s\"},\"beatsPerMinute\":\"66\"}}]")
                : List.of());

        service().sync("uid-1", GoogleHealthSyncService.Trigger.MANUAL);

        Map<String, MetricSyncState> metrics = connections.find("uid-1", "GOOGLE_HEALTH").orElseThrow().metrics();
        assertThat(metrics.get("heart_rate_samples").availability()).isEqualTo("HAS_DATA");
        assertThat(metrics.get("heart_rate_samples").sourceFamily()).isEqualTo("google-wearables");
        assertThat(metrics.get("heart_rate_samples").lastError()).isNull();
        assertThat(samples.of("heart-rate")).singleElement().satisfies(bucket -> {
            assertThat(bucket.origin()).isEqualTo("WEARABLE");
            assertThat(bucket.provenance()).singleElement().satisfies(source -> {
                assertThat(source.platform()).isEqualTo("FITBIT");
                assertThat(source.deviceDisplayName()).isEqualTo("Fitbit Air");
            });
        });
        assertThat(metrics.get("core_temperature_samples").availability()).isEqualTo("UNSUPPORTED");
        verify(api, never()).listDataPoints(anyString(), eq("core-body-temperature"), anyString(), any(),
                anyBoolean(), anyInt(), any());
    }

    @Test
    void exerciseSessionsAreKeptOnlyInsideTheSyncWindowWithTheirOwnOrigin() {
        connect(GoogleHealthScopes.REQUESTED, null);
        when(api.listDataPoints(eq("access"), eq("exercise"), anyString(), isNull(), eq(false), eq(25), any()))
                .thenReturn(json("["
                        + exercise("in", "2026-11-11T16:00:00Z", "PASSIVELY_MEASURED") + ","
                        + exercise("manual", "2026-11-10T16:00:00Z", "MANUAL") + ","
                        // Returned by the widened civil-day filter but starting before the 30-day window.
                        + exercise("before", "2026-10-12T22:00:00Z", "PASSIVELY_MEASURED") + "]"));

        service().sync("uid-1", GoogleHealthSyncService.Trigger.MANUAL);

        assertThat(sessions.sessions.values()).extracting(session -> session.externalId())
                .containsExactlyInAnyOrder("in", "manual");
        assertThat(sessions.sessions.values()).filteredOn(session -> "manual".equals(session.externalId()))
                .singleElement().satisfies(session -> assertThat(session.origin()).isEqualTo("MANUAL"));
    }

    @Test
    void manualEntriesFromTheFitbitAppAreNeverTaggedAsWearable() {
        connect(GoogleHealthScopes.REQUESTED, null);
        when(api.listDataPoints(eq("access"), eq("weight"), anyString(), isNull(), eq(false), anyInt(), any()))
                .thenReturn(json("[{\"dataSource\":{\"recordingMethod\":\"MANUAL\",\"platform\":\"FITBIT\"},"
                        + "\"weight\":{\"sampleTime\":{\"physicalTime\":\"2026-11-10T06:00:00Z\",\"civilTime\":"
                        + "{\"date\":{\"year\":2026,\"month\":11,\"day\":10}}},\"weightGrams\":\"80000\"}}]"));

        service().sync("uid-1", GoogleHealthSyncService.Trigger.MANUAL);

        assertThat(daily.of("weight")).singleElement()
                .satisfies(document -> assertThat(document.origin()).isEqualTo("MANUAL"));
    }

    @Test
    void highVolumeMetricCannotStarveOtherMetricsWithinARun() {
        connect(GoogleHealthScopes.REQUESTED, null);
        MutableClock time = useMutableClock();
        // Heart rate is expensive (4 s per 6-hour chunk); everything else is cheap.
        costPerChunk(time, "heart-rate", Duration.ofSeconds(4));

        var response = service().sync("uid-1", GoogleHealthSyncService.Trigger.MANUAL);

        Map<String, MetricSyncState> metrics = connections.find("uid-1", "GOOGLE_HEALTH").orElseThrow().metrics();
        // Every metric got work in this run: none is left without a state.
        assertThat(metrics.keySet()).containsAll(GoogleHealthMetricCatalog.all().stream().map(m -> m.key()).toList());
        assertThat(response.syncedMetrics()).contains("resting_heart_rate", "hrv", "spo2", "steps", "sleep_sessions",
                "exercise_sessions");
        assertThat(response.pendingMetrics()).contains("heart_rate_samples");
        assertThat(response.failedMetrics()).isEmpty();
        // Unfinished and no data seen yet: not reported as NO_DATA.
        assertThat(metrics.get("heart_rate_samples").availability()).isEqualTo("UNKNOWN");
        // The run stopped at the budget: no sample chunk started with less than 3 s left.
        assertThat(Duration.between(NOW, time.instant())).isLessThanOrEqualTo(Duration.ofSeconds(20));
    }

    @Test
    void schedulingIsFairAcrossRunsUsingPersistedAttemptTimes() {
        connect(GoogleHealthScopes.REQUESTED, null);
        MutableClock time = useMutableClock();
        for (String type : List.of("heart-rate", "heart-rate-variability", "oxygen-saturation",
                "core-body-temperature", "blood-glucose", "steps", "distance")) {
            costPerChunk(time, type, Duration.ofSeconds(10));
        }

        // Run 1: cheap metrics, then room for two sample chunks only (heart rate, HRV, in catalog order).
        var first = service().sync("uid-1", GoogleHealthSyncService.Trigger.MANUAL);
        assertThat(first.pendingMetrics()).contains("spo2_samples", "core_temperature_samples");
        assertThat(connections.find("uid-1", "GOOGLE_HEALTH").orElseThrow().metrics()).doesNotContainKey("spo2_samples");

        // Run 2: the metrics that waited go first, before heart rate gets another chunk.
        time.set(NOW.plus(Duration.ofMinutes(5)));
        service().sync("uid-1", GoogleHealthSyncService.Trigger.MANUAL);

        Map<String, MetricSyncState> metrics = connections.find("uid-1", "GOOGLE_HEALTH").orElseThrow().metrics();
        assertThat(metrics).containsKeys("spo2_samples", "core_temperature_samples");
        verify(api, times(1)).listDataPoints(anyString(), eq("heart-rate"), anyString(), any(), anyBoolean(), anyInt(),
                any());
        assertThat(GoogleHealthSyncService.scheduleOrder(connections.find("uid-1", "GOOGLE_HEALTH").orElseThrow())
                .stream().map(m -> m.key()).toList().indexOf("heart_rate_samples"))
                .as("recently attempted heart rate is no longer first")
                .isGreaterThan(0);
    }

    @Test
    void backfillResumesExactlyAtTheCheckpointWithoutReReadingHistory() {
        Instant nov8 = Instant.parse("2026-11-08T00:00:00Z");
        connect(GoogleHealthScopes.REQUESTED, null, Map.of("heart_rate_samples", new MetricSyncState("HAS_DATA",
                "google-wearables", nov8, NOW.minus(Duration.ofHours(1)), NOW.minus(Duration.ofHours(1)), null, 10L,
                nov8)));

        service().sync("uid-1", GoogleHealthSyncService.Trigger.MANUAL);

        List<String> filters = filtersFor("heart-rate");
        assertThat(filters.get(0)).contains(">= \"2026-11-08T00:00:00Z\"");
        assertThat(filters).noneMatch(filter -> filter.contains("2026-11-07"));
        // Nov 8 00:00 → Nov 12 10:00 in 6-hour chunks: 17 full + 1 partial.
        assertThat(filters).hasSize(18);
        MetricSyncState state = connections.find("uid-1", "GOOGLE_HEALTH").orElseThrow().metrics()
                .get("heart_rate_samples");
        assertThat(state.syncedThrough()).isEqualTo(NOW);
        // Chunks read 2+ days after they ended are settled; the last 2 days still await one reconciliation read.
        assertThat(state.reconciledThrough()).isEqualTo(Instant.parse("2026-11-10T06:00:00Z"));
    }

    @Test
    void settledChunksAreReadOnceMoreToCatchLateUploadsAndThenNotAgain() {
        connect(GoogleHealthScopes.REQUESTED, null, Map.of("heart_rate_samples", new MetricSyncState("HAS_DATA",
                "google-wearables", NOW.minus(Duration.ofHours(1)), NOW.minus(Duration.ofHours(1)),
                NOW.minus(Duration.ofHours(1)), null, 10L, Instant.parse("2026-11-09T12:00:00Z"))));
        MutableClock time = useMutableClock();
        // A point uploaded late for Nov 9 13:00: present only when that window is read again.
        when(api.listDataPoints(eq("access"), eq("heart-rate"), anyString(), eq("google-wearables"), eq(false),
                anyInt(), any())).thenAnswer(invocation -> filterContains(invocation.getArgument(2), "2026-11-09T12")
                ? json("[{\"heartRate\":{\"sampleTime\":{\"physicalTime\":\"2026-11-09T13:05:00Z\"},"
                        + "\"beatsPerMinute\":\"61\"}}]")
                : List.of());

        service().sync("uid-1", GoogleHealthSyncService.Trigger.MANUAL);

        assertThat(filtersFor("heart-rate").stream().map(GoogleHealthSyncServiceTests::windowStart).toList())
                .containsExactly("2026-11-09T12:00:00Z", "2026-11-09T18:00:00Z", "2026-11-10T00:00:00Z",
                        "2026-11-12T06:00:00Z");
        assertThat(samples.of("heart-rate")).singleElement()
                .satisfies(bucket -> assertThat(bucket.bucketStart()).isEqualTo(Instant.parse("2026-11-09T13:00:00Z")));
        MetricSyncState state = connections.find("uid-1", "GOOGLE_HEALTH").orElseThrow().metrics()
                .get("heart_rate_samples");
        assertThat(state.reconciledThrough()).isEqualTo(Instant.parse("2026-11-10T06:00:00Z"));
        assertThat(state.syncedThrough()).isEqualTo(NOW);

        // Six hours later exactly one more chunk has settled: it is read once; earlier ones are not read again.
        org.mockito.Mockito.clearInvocations(api);
        time.set(NOW.plus(Duration.ofHours(6)));
        service().sync("uid-1", GoogleHealthSyncService.Trigger.MANUAL);

        assertThat(filtersFor("heart-rate").stream().map(GoogleHealthSyncServiceTests::windowStart).toList())
                .containsExactly("2026-11-10T06:00:00Z", "2026-11-12T06:00:00Z", "2026-11-12T12:00:00Z");
        // Re-reading is idempotent: same deterministic bucket, no duplicates.
        assertThat(samples.of("heart-rate")).hasSize(1);
    }

    @Test
    void checkpointsWrittenBeforeReconciliationExistedReadTheLastSettleWindowOnce() {
        connect(GoogleHealthScopes.REQUESTED, null, Map.of("heart_rate_samples", new MetricSyncState("HAS_DATA",
                "google-wearables", Instant.parse("2026-11-10T00:00:00Z"), NOW.minus(Duration.ofHours(1)),
                NOW.minus(Duration.ofHours(1)), null, 48L)));

        service().sync("uid-1", GoogleHealthSyncService.Trigger.MANUAL);

        // Legacy checkpoint Nov 10 00:00 → one reconciliation read of the 2 days before it (Nov 8 00:00 up to the
        // checkpoint), then forward from the checkpoint; no window is read twice in the run.
        List<String> starts = filtersFor("heart-rate").stream().map(GoogleHealthSyncServiceTests::windowStart).toList();
        assertThat(starts.get(0)).isEqualTo("2026-11-08T00:00:00Z");
        assertThat(starts).doesNotHaveDuplicates().contains("2026-11-10T00:00:00Z", "2026-11-12T06:00:00Z");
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

    // ---- GH-3: a deletion always wins over an older sync -------------------------------------------------------------

    @Test
    void deletionThatTookAnExpiredLeaseWinsOverTheOlderSyncStillWaitingOnGoogle() {
        connect(GoogleHealthScopes.REQUESTED, null);
        MutableClock time = useMutableClock();
        stubStepsAndSleepWithData();
        int[] heartRateCalls = {0};
        when(api.listDataPoints(eq("access"), eq("heart-rate"), anyString(), any(), anyBoolean(), anyInt(), any()))
                .thenAnswer(invocation -> {
                    if (++heartRateCalls[0] == 3) {
                        // Google hangs on this chunk beyond the lease; meanwhile the user deletes the stored data.
                        time.set(time.instant().plus(Duration.ofMinutes(3)));
                        var deletion = deletionService(time).deleteStoredData("uid-1");
                        assertThat(deletion.status()).isEqualTo("DONE");
                        return json("[{\"heartRate\":{\"sampleTime\":{\"physicalTime\":\"2026-11-12T09:30:00Z\"},"
                                + "\"beatsPerMinute\":\"66\"}}]");
                    }
                    return List.of();
                });

        var response = service().sync("uid-1", GoogleHealthSyncService.Trigger.MANUAL);

        // The older sync wrote nothing after the deletion: no data, no checkpoints, no sync summary.
        assertThat(samples.buckets).isEmpty();
        assertThat(daily.metrics).isEmpty();
        assertThat(sessions.sessions).isEmpty();
        ProviderConnectionDocument stored = connections.find("uid-1", "GOOGLE_HEALTH").orElseThrow();
        assertThat(stored.metrics()).isEmpty();
        assertThat(stored.dataDeletion().status()).isEqualTo("DONE");
        assertThat(stored.lastSyncAt()).isNull();
        assertThat(response.result()).isEqualTo("PARTIAL");
        assertThat(response.pendingMetrics()).contains("heart_rate_samples");
        assertThat(heartRateCalls[0]).isEqualTo(3);
        assertThat(connections.leaseOwners).isEmpty();
    }

    @Test
    void syncStopsAtTheNextChunkWhenADeletionTookAndReleasedTheLeaseInBetween() {
        connect(GoogleHealthScopes.REQUESTED, null);
        MutableClock time = useMutableClock();
        stubStepsAndSleepWithData();
        connections.beforeRenew = () -> {
            if (connections.renewals == 4) {
                time.set(time.instant().plus(Duration.ofMinutes(3)));
                deletionService(time).deleteStoredData("uid-1");
            }
        };

        var response = service().sync("uid-1", GoogleHealthSyncService.Trigger.MANUAL);

        assertThat(response.result()).isEqualTo("PARTIAL");
        assertThat(daily.metrics).isEmpty();
        assertThat(sessions.sessions).isEmpty();
        ProviderConnectionDocument stored = connections.find("uid-1", "GOOGLE_HEALTH").orElseThrow();
        assertThat(stored.metrics()).isEmpty();
        assertThat(stored.lastSyncAt()).isNull();
        // The released lease was never taken again by the older sync.
        assertThat(connections.leaseOwners).isEmpty();
    }

    @Test
    void healthySyncRenewsItsLeaseBeforeEveryChunkSoADeletionMustWait() {
        connect(GoogleHealthScopes.REQUESTED, null);
        connections.beforeRenew = () -> {
            if (connections.renewals == 2) {
                assertThatThrownBy(() -> deletionService(clock).deleteStoredData("uid-1"))
                        .isInstanceOf(GoogleHealthConflictException.class)
                        .extracting("reason").isEqualTo("SYNC_IN_PROGRESS");
            }
        };

        var response = service().sync("uid-1", GoogleHealthSyncService.Trigger.MANUAL);

        assertThat(response.result()).isEqualTo("SUCCESS");
        assertThat(connections.renewals).isGreaterThan(GoogleHealthMetricCatalog.all().size());
    }

    @Test
    void chunkTimeLimitIsReportedAsPendingNotFailed() {
        connect(GoogleHealthScopes.REQUESTED, null);
        when(api.listDataPoints(eq("access"), eq("heart-rate"), anyString(), any(), anyBoolean(), anyInt(), any()))
                .thenThrow(new GoogleHealthApiException(429, GoogleHealthApiClient.TIME_BUDGET_EXHAUSTED));

        var response = service().sync("uid-1", GoogleHealthSyncService.Trigger.MANUAL);

        assertThat(response.result()).isEqualTo("PARTIAL");
        assertThat(response.pendingMetrics()).contains("heart_rate_samples");
        assertThat(response.failedMetrics()).isEmpty();
        assertThat(connections.find("uid-1", "GOOGLE_HEALTH").orElseThrow().metrics().get("heart_rate_samples")
                .lastError()).isNull();
    }

    @Test
    void everyChunkGetsATimeLimitWellInsideItsRenewedLease() {
        connect(GoogleHealthScopes.REQUESTED, null);
        List<Instant> limits = new ArrayList<>();
        when(api.listDataPoints(eq("access"), eq("heart-rate"), anyString(), any(), anyBoolean(), anyInt(), any()))
                .thenAnswer(invocation -> {
                    limits.add(invocation.<GoogleHealthApiClient.CallCounter>getArgument(6).deadline());
                    return List.of();
                });

        service().sync("uid-1", GoogleHealthSyncService.Trigger.MANUAL);

        assertThat(limits).isNotEmpty().allSatisfy(limit -> assertThat(limit).isEqualTo(NOW.plusSeconds(60)));
        assertThat(GoogleHealthSyncService.CHUNK_TIME_LIMIT.plusSeconds(25)
                .plus(GoogleHealthSyncService.LEASE_WRITE_MARGIN))
                .isLessThan(GoogleHealthSyncService.LEASE_DURATION);
    }

    // ---- GH-6 ----------------------------------------------------------------------------------------------------------

    @Test
    void unreadablePairedDeviceMetadataNeverFailsTheSync() {
        connect(GoogleHealthScopes.REQUESTED, null);
        when(api.pairedDevices("access")).thenThrow(new java.time.format.DateTimeParseException("bad", "x", 0));

        var response = service().sync("uid-1", GoogleHealthSyncService.Trigger.MANUAL);

        assertThat(response.result()).isEqualTo("SUCCESS");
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
                .thenAnswer(invocation -> filterContains(invocation.getArgument(2), "2026-11-12T06")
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

    private GoogleHealthDataDeletionService deletionService(Clock deletionClock) {
        return new GoogleHealthDataDeletionService(GoogleHealthTestSupport.properties(), connections, samples, daily,
                sessions, new GoogleHealthLatestReadingsWriter(sensorReadings), deletionClock);
    }

    private void stubStepsAndSleepWithData() {
        when(api.dailyRollUp(eq("access"), eq("steps"), any(), any(), any(), anyInt(), any()))
                .thenReturn(json("[{\"civilStartTime\":{\"date\":{\"year\":2026,\"month\":11,\"day\":11}},"
                        + "\"steps\":{\"countSum\":\"9100\"}}]"));
        when(api.listDataPoints(eq("access"), eq("sleep"), anyString(), isNull(), eq(true), eq(25), any()))
                .thenReturn(json("[{\"sleep\":{\"interval\":{\"startTime\":\"2026-11-11T21:00:00Z\","
                        + "\"endTime\":\"2026-11-12T05:00:00Z\"},\"summary\":{\"minutesAsleep\":\"420\"}}}]"));
    }

    private List<String> filtersFor(String dataType) {
        var filters = ArgumentCaptor.forClass(String.class);
        verify(api, org.mockito.Mockito.atLeastOnce()).listDataPoints(anyString(), eq(dataType), filters.capture(),
                any(), anyBoolean(), anyInt(), any());
        return filters.getAllValues();
    }

    private static String exercise(String id, String start, String recordingMethod) {
        Instant startTime = Instant.parse(start);
        return "{\"name\":\"users/me/dataTypes/exercise/dataPoints/" + id + "\",\"dataSource\":{\"recordingMethod\":\""
                + recordingMethod + "\",\"platform\":\"FITBIT\"},\"exercise\":{\"exerciseType\":\"RUN\",\"interval\":"
                + "{\"startTime\":\"" + startTime + "\",\"endTime\":\"" + startTime.plusSeconds(1800) + "\"}}}";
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

    private MutableClock useMutableClock() {
        MutableClock time = new MutableClock(NOW);
        clock = time;
        return time;
    }

    /** Each Google list call for {@code dataType} advances the clock by {@code cost} (simulated download time). */
    private void costPerChunk(MutableClock time, String dataType, Duration cost) {
        when(api.listDataPoints(anyString(), eq(dataType), anyString(), any(), anyBoolean(), anyInt(), any()))
                .thenAnswer(invocation -> {
                    time.set(time.instant().plus(cost));
                    return List.of();
                });
    }

    /** The lower bound of a time filter, e.g. {@code 2026-11-09T12:00:00Z}. */
    private static String windowStart(String filter) {
        int open = filter.indexOf(">= \"") + 4;
        return filter.substring(open, filter.indexOf('"', open));
    }

    private static final class MutableClock extends Clock {
        private Instant current;

        MutableClock(Instant start) {
            this.current = start;
        }

        void set(Instant instant) {
            this.current = instant;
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
            return current;
        }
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
