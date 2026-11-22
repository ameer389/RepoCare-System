package com.repocare.backend.firebase.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.google.api.core.ApiFutures;
import com.google.cloud.Timestamp;
import com.google.cloud.firestore.CollectionReference;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.Query;
import com.google.cloud.firestore.QueryDocumentSnapshot;
import com.google.cloud.firestore.QuerySnapshot;
import com.repocare.backend.firebase.FirestorePersistenceException;
import com.repocare.backend.firebase.document.SensorReadingDocument;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class FirestoreSensorReadingReadRepositoryTests {

    private static final String UID = "uid-123";

    private Firestore firestore;
    private CollectionReference collection;
    /** {@code whereEqualTo("uid")}: returns itself for range, order, and limit calls on the uid-only path. */
    private Query uidQuery;
    private FirestoreSensorReadingReadRepository repository;

    @BeforeEach
    void setUp() {
        firestore = mock(Firestore.class);
        collection = mock(CollectionReference.class);
        uidQuery = mock(Query.class, RETURNS_SELF);
        when(firestore.collection("sensorReadings")).thenReturn(collection);
        when(collection.whereEqualTo("uid", UID)).thenReturn(uidQuery);
        repository = new FirestoreSensorReadingReadRepository(firestore);
    }

    // ---- findByUid ----

    @Test
    void findByUidWithoutFiltersOrdersAndLimitsInFirestore() {
        returns(uidQuery, reading("r3", "dev-1", "spo2", "2026-07-04T12:00:00Z"),
                reading("r2", "dev-1", "heartRate", "2026-07-04T11:00:00Z"));

        List<SensorReadingDocument> readings = repository.findByUid(UID, null, null, null, null, 50);

        assertThat(readings).extracting(SensorReadingDocument::readingId).containsExactly("r3", "r2");
        verify(collection).whereEqualTo("uid", UID);
        verify(uidQuery, never()).whereEqualTo(eq("readingType"), any());
        verify(uidQuery, never()).whereGreaterThanOrEqualTo(anyString(), any());
        verify(uidQuery, never()).whereLessThanOrEqualTo(anyString(), any());
        verify(uidQuery).orderBy("recordedAt", Query.Direction.DESCENDING);
        verify(uidQuery).limit(50);
    }

    @Test
    void findByUidWithReadingTypeFiltersInFirestoreOnTheTypeIndex() {
        Query typeQuery = typeQuery("spo2");
        returns(typeQuery, reading("r1", "dev-1", "spo2", "2026-07-04T12:00:00Z"));

        List<SensorReadingDocument> readings = repository.findByUid(UID, null, "spo2", null, null, 10);

        assertThat(readings).extracting(SensorReadingDocument::readingId).containsExactly("r1");
        verify(uidQuery).whereEqualTo("readingType", "spo2");
        verify(typeQuery).orderBy("recordedAt", Query.Direction.DESCENDING);
        verify(typeQuery).limit(10);
    }

    @Test
    void findByUidTreatsABlankReadingTypeAsNoFilter() {
        returns(uidQuery);

        repository.findByUid(UID, " ", "", null, null, 10);

        verify(uidQuery, never()).whereEqualTo(eq("readingType"), any());
        verify(uidQuery).limit(10);
    }

    @Test
    void findByUidAppliesFromAndToAsInclusiveFirestoreRangeFilters() {
        Instant from = Instant.parse("2026-07-01T00:00:00Z");
        Instant to = Instant.parse("2026-07-04T23:59:59Z");
        Query typeQuery = typeQuery("heartRate");
        returns(typeQuery);

        repository.findByUid(UID, null, "heartRate", from, to, 2000);

        verify(typeQuery).whereGreaterThanOrEqualTo("recordedAt", timestamp(from));
        verify(typeQuery).whereLessThanOrEqualTo("recordedAt", timestamp(to));
        verify(typeQuery).orderBy("recordedAt", Query.Direction.DESCENDING);
        verify(typeQuery).limit(2000);
    }

    @Test
    void findByUidAppliesOnlyTheBoundThatIsGiven() {
        Instant from = Instant.parse("2026-07-01T00:00:00Z");
        returns(uidQuery);

        repository.findByUid(UID, null, null, from, null, 50);

        verify(uidQuery).whereGreaterThanOrEqualTo("recordedAt", timestamp(from));
        verify(uidQuery, never()).whereLessThanOrEqualTo(anyString(), any());
    }

    @Test
    void findByUidFiltersDeviceInMemoryAfterABoundedOverFetch() {
        Query typeQuery = typeQuery("spo2");
        returns(typeQuery,
                reading("other-new", "dev-2", "spo2", "2026-07-04T13:00:00Z"),
                reading("mine-1", "dev-1", "spo2", "2026-07-04T12:00:00Z"),
                reading("other-old", "dev-2", "spo2", "2026-07-04T11:00:00Z"),
                reading("mine-2", "dev-1", "spo2", "2026-07-04T10:00:00Z"),
                reading("mine-3", "dev-1", "spo2", "2026-07-04T09:00:00Z"));

        List<SensorReadingDocument> readings = repository.findByUid(UID, "dev-1", "spo2", null, null, 2);

        assertThat(readings).extracting(SensorReadingDocument::readingId).containsExactly("mine-1", "mine-2");
        verify(typeQuery).limit(2 * FirestoreSensorReadingReadRepository.DEVICE_FILTER_OVERFETCH_FACTOR);
        verify(uidQuery, never()).whereEqualTo(eq("deviceId"), any());
        verify(typeQuery, never()).whereEqualTo(eq("deviceId"), any());
    }

    @Test
    void fetchLimitOverFetchesOnlyForADeviceFilterAndStaysBounded() {
        assertThat(FirestoreSensorReadingReadRepository.fetchLimit(50, null)).isEqualTo(50);
        assertThat(FirestoreSensorReadingReadRepository.fetchLimit(50, " ")).isEqualTo(50);
        assertThat(FirestoreSensorReadingReadRepository.fetchLimit(50, "dev-1")).isEqualTo(250);
        assertThat(FirestoreSensorReadingReadRepository.fetchLimit(200, "dev-1")).isEqualTo(1000);
        // Capped at the max fetch, but never below the requested limit.
        assertThat(FirestoreSensorReadingReadRepository.fetchLimit(500, "dev-1")).isEqualTo(2000);
        assertThat(FirestoreSensorReadingReadRepository.fetchLimit(3000, "dev-1")).isEqualTo(3000);
    }

    @Test
    void findByUidWithNonPositiveLimitReturnsNothingWithoutQuerying() {
        assertThat(repository.findByUid(UID, null, null, null, null, 0)).isEmpty();
        verifyNoInteractions(firestore);
    }

    @Test
    void findByUidStillReturnsGoogleHealthLatestDocuments() {
        Map<String, Object> googleHealth = data("gh_uid-123_heartRate", "google-health", "heartRate",
                "2026-07-04T12:00:00Z");
        googleHealth.put("deviceName", "Google Health");
        googleHealth.put("source", "EXTERNAL_API");
        googleHealth.put("metadata", Map.of("provider", "google-health", "aggregation", "LATEST_SAMPLE"));
        Query typeQuery = typeQuery("heartRate");
        returns(typeQuery, snapshot("gh_uid-123_heartRate", googleHealth));

        List<SensorReadingDocument> readings = repository.findByUid(UID, null, "heartRate", null, null, 50);

        assertThat(readings).singleElement().satisfies(reading -> {
            assertThat(reading.readingId()).isEqualTo("gh_uid-123_heartRate");
            assertThat(reading.deviceId()).isEqualTo("google-health");
            assertThat(reading.source()).isEqualTo("EXTERNAL_API");
            assertThat(reading.recordedAt()).isEqualTo(Instant.parse("2026-07-04T12:00:00Z"));
        });
    }

    @Test
    void findByUidWrapsAFailedQuery() {
        when(uidQuery.get()).thenReturn(ApiFutures.immediateFailedFuture(
                new ExecutionException("index missing", new RuntimeException("FAILED_PRECONDITION"))));

        assertThatThrownBy(() -> repository.findByUid(UID, null, null, null, null, 50))
                .isInstanceOf(FirestorePersistenceException.class)
                .hasMessage("Failed to read sensor readings.");
    }

    // ---- findLatestCandidatesByUid ----

    @Test
    void latestWithoutTypeRunsOneSmallQueryPerSharedTypeAndMergesNewestFirst() {
        Query heartRate = typeQuery("heartRate");
        Query spo2 = typeQuery("spo2");
        Query bodyTemperature = typeQuery("bodyTemperature");
        Query stressLevel = typeQuery("stressLevel");
        Query glucose = typeQuery("glucose");
        returns(heartRate, reading("hr", "dev-1", "heartRate", "2026-07-04T10:00:00Z"));
        returns(spo2, reading("sp", "dev-1", "spo2", "2026-07-04T12:00:00Z"));
        returns(bodyTemperature, reading("bt", "dev-1", "bodyTemperature", "2026-07-04T11:00:00Z"));
        returns(stressLevel);
        returns(glucose, reading("gl", "glucose-source", "glucose", "2026-07-03T08:00:00Z"));

        List<SensorReadingDocument> candidates = repository.findLatestCandidatesByUid(UID, null, null, 200);

        assertThat(candidates).extracting(SensorReadingDocument::readingId).containsExactly("sp", "bt", "hr", "gl");
        for (Query typeQuery : List.of(heartRate, spo2, bodyTemperature, stressLevel, glucose)) {
            verify(typeQuery).orderBy("recordedAt", Query.Direction.DESCENDING);
            verify(typeQuery).limit(FirestoreSensorReadingReadRepository.LATEST_PER_TYPE_LIMIT);
        }
        verify(uidQuery, never()).limit(anyInt());
    }

    @Test
    void latestWithTypeRunsOnlyThatTypeQuery() {
        Query spo2 = typeQuery("spo2");
        returns(spo2, reading("sp", "dev-1", "spo2", "2026-07-04T12:00:00Z"));

        List<SensorReadingDocument> candidates = repository.findLatestCandidatesByUid(UID, null, "spo2", 200);

        assertThat(candidates).extracting(SensorReadingDocument::readingId).containsExactly("sp");
        verify(uidQuery).whereEqualTo("readingType", "spo2");
        verify(uidQuery, never()).whereEqualTo("readingType", "heartRate");
        verify(spo2).limit(FirestoreSensorReadingReadRepository.LATEST_PER_TYPE_LIMIT);
    }

    @Test
    void latestFiltersDeviceInMemoryWithAnOverFetchedPerTypeQuery() {
        Query heartRate = typeQuery("heartRate");
        returns(heartRate,
                reading("band-new", "dev-band", "heartRate", "2026-07-04T12:00:00Z"),
                reading("gh", "google-health", "heartRate", "2026-07-04T11:30:00Z"),
                reading("band-old", "dev-band", "heartRate", "2026-07-04T11:00:00Z"));

        List<SensorReadingDocument> candidates =
                repository.findLatestCandidatesByUid(UID, "google-health", "heartRate", 200);

        assertThat(candidates).extracting(SensorReadingDocument::readingId).containsExactly("gh");
        verify(heartRate).limit(FirestoreSensorReadingReadRepository.LATEST_PER_TYPE_LIMIT
                * FirestoreSensorReadingReadRepository.DEVICE_FILTER_OVERFETCH_FACTOR);
        verify(heartRate, never()).whereEqualTo(eq("deviceId"), any());
    }

    @Test
    void latestAppliesTheOverallLimitAfterMerging() {
        Query heartRate = typeQuery("heartRate");
        Query spo2 = typeQuery("spo2");
        returns(heartRate, reading("hr-1", "dev-1", "heartRate", "2026-07-04T12:00:00Z"),
                reading("hr-2", "dev-1", "heartRate", "2026-07-04T09:00:00Z"));
        returns(spo2, reading("sp-1", "dev-1", "spo2", "2026-07-04T11:00:00Z"));
        returns(typeQuery("bodyTemperature"));
        returns(typeQuery("stressLevel"));
        returns(typeQuery("glucose"));

        List<SensorReadingDocument> candidates = repository.findLatestCandidatesByUid(UID, null, null, 2);

        assertThat(candidates).extracting(SensorReadingDocument::readingId).containsExactly("hr-1", "sp-1");
    }

    // ---- helpers ----

    /** The query returned by {@code uidQuery.whereEqualTo("readingType", type)}; returns itself for later calls. */
    private Query typeQuery(String readingType) {
        Query query = mock(Query.class, RETURNS_SELF);
        when(uidQuery.whereEqualTo("readingType", readingType)).thenReturn(query);
        return query;
    }

    private void returns(Query query, QueryDocumentSnapshot... documents) {
        QuerySnapshot snapshot = mock(QuerySnapshot.class);
        when(snapshot.getDocuments()).thenReturn(List.of(documents));
        when(query.get()).thenReturn(ApiFutures.immediateFuture(snapshot));
    }

    private QueryDocumentSnapshot reading(String readingId, String deviceId, String readingType, String recordedAt) {
        return snapshot(readingId, data(readingId, deviceId, readingType, recordedAt));
    }

    private Map<String, Object> data(String readingId, String deviceId, String readingType, String recordedAt) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("uid", UID);
        data.put("readingId", readingId);
        data.put("deviceId", deviceId);
        data.put("deviceName", "Device");
        data.put("readingType", readingType);
        data.put("value", 70.0);
        data.put("unit", "bpm");
        data.put("quality", "VALID");
        data.put("source", "FLUTTER_BLE");
        data.put("recordedAt", timestamp(Instant.parse(recordedAt)));
        data.put("receivedAt", timestamp(Instant.parse(recordedAt)));
        data.put("syncBatchId", null);
        return data;
    }

    private QueryDocumentSnapshot snapshot(String id, Map<String, Object> data) {
        QueryDocumentSnapshot snapshot = mock(QueryDocumentSnapshot.class);
        when(snapshot.getId()).thenReturn(id);
        when(snapshot.getData()).thenReturn(data);
        return snapshot;
    }

    private static Timestamp timestamp(Instant instant) {
        return Timestamp.ofTimeSecondsAndNanos(instant.getEpochSecond(), instant.getNano());
    }
}
