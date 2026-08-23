package com.repocare.backend.firebase.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.google.api.core.ApiFutures;
import com.google.cloud.Timestamp;
import com.google.cloud.firestore.CollectionReference;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.Query;
import com.google.cloud.firestore.QueryDocumentSnapshot;
import com.google.cloud.firestore.QuerySnapshot;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class FirestoreReadRepositorySortingTests {

    private static final String UID = "uid-123";

    @Test
    void medicalReportsQueryByUidOnlyAndSortByUploadedAtInJava() {
        Firestore firestore = mock(Firestore.class);
        CollectionReference collection = mock(CollectionReference.class);
        Query uidQuery = mock(Query.class);
        QuerySnapshot querySnapshot = mock(QuerySnapshot.class);
        FirestoreMedicalReportReadRepository repository = new FirestoreMedicalReportReadRepository(firestore);

        when(firestore.collection("medicalReports")).thenReturn(collection);
        when(collection.whereEqualTo("uid", UID)).thenReturn(uidQuery);
        when(uidQuery.get()).thenReturn(ApiFutures.immediateFuture(querySnapshot));
        List<QueryDocumentSnapshot> documents = List.of(
                snapshot("old", Map.of(
                        "uid", UID,
                        "reportId", "old",
                        "reportName", "Old CBC",
                        "reportType", "CBC",
                        "status", "COMPLETED",
                        "reportDate", "2026-06-19",
                        "uploadedAt", timestamp("2026-06-19T13:25:11Z"))),
                snapshot("new", Map.of(
                        "uid", UID,
                        "reportId", "new",
                        "reportName", "New CBC",
                        "reportType", "CBC",
                        "status", "COMPLETED",
                        "reportDate", "2026-06-20",
                        "uploadedAt", timestamp("2026-06-20T13:25:11Z"))));
        when(querySnapshot.getDocuments()).thenReturn(documents);

        var reports = repository.findByUidOrderByUploadedAtDesc(UID);

        assertThat(reports).extracting("reportId").containsExactly("new", "old");
        verify(collection).whereEqualTo("uid", UID);
        verify(uidQuery, never()).orderBy(anyString(), any(Query.Direction.class));
    }

    @Test
    void alertsQueryByUidOnlyAndSortByCreatedAtInJava() {
        Firestore firestore = mock(Firestore.class);
        CollectionReference collection = mock(CollectionReference.class);
        Query uidQuery = mock(Query.class);
        QuerySnapshot querySnapshot = mock(QuerySnapshot.class);
        FirestoreHealthAlertReadRepository repository = new FirestoreHealthAlertReadRepository(firestore);

        when(firestore.collection("healthAlerts")).thenReturn(collection);
        when(collection.whereEqualTo("uid", UID)).thenReturn(uidQuery);
        when(uidQuery.get()).thenReturn(ApiFutures.immediateFuture(querySnapshot));
        List<QueryDocumentSnapshot> documents = List.of(
                snapshot("old-alert", alertData("old-alert", "2026-07-03T10:00:00Z")),
                snapshot("new-alert", alertData("new-alert", "2026-07-03T17:30:00Z")));
        when(querySnapshot.getDocuments()).thenReturn(documents);

        var alerts = repository.findByUid(UID);

        assertThat(alerts).extracting("alertId").containsExactly("new-alert", "old-alert");
        verify(collection).whereEqualTo("uid", UID);
        verify(uidQuery, never()).orderBy(anyString(), any(Query.Direction.class));
    }

    @Test
    void devicesQueryByUidOnlyAndSortByUpdatedAtInJava() {
        Firestore firestore = mock(Firestore.class);
        CollectionReference collection = mock(CollectionReference.class);
        Query uidQuery = mock(Query.class);
        QuerySnapshot querySnapshot = mock(QuerySnapshot.class);
        FirestoreDeviceReadRepository repository = new FirestoreDeviceReadRepository(firestore);

        when(firestore.collection("devices")).thenReturn(collection);
        when(collection.whereEqualTo("uid", UID)).thenReturn(uidQuery);
        when(uidQuery.get()).thenReturn(ApiFutures.immediateFuture(querySnapshot));
        List<QueryDocumentSnapshot> documents = List.of(
                snapshot("old-device", deviceData("old-device", "2026-07-04T08:30:00Z")),
                snapshot("new-device", deviceData("new-device", "2026-07-04T12:00:00Z")));
        when(querySnapshot.getDocuments()).thenReturn(documents);

        var devices = repository.findByUidOrderByUpdatedAtDesc(UID);

        assertThat(devices).extracting("deviceId").containsExactly("new-device", "old-device");
        verify(collection).whereEqualTo("uid", UID);
        verify(uidQuery, never()).orderBy(anyString(), any(Query.Direction.class));
    }

    @Test
    void sensorReadingsQueryByUidOnlyThenFilterSortAndLimitInJava() {
        Firestore firestore = mock(Firestore.class);
        CollectionReference collection = mock(CollectionReference.class);
        Query uidQuery = mock(Query.class);
        QuerySnapshot querySnapshot = mock(QuerySnapshot.class);
        FirestoreSensorReadingReadRepository repository = new FirestoreSensorReadingReadRepository(firestore);

        when(firestore.collection("sensorReadings")).thenReturn(collection);
        when(collection.whereEqualTo("uid", UID)).thenReturn(uidQuery);
        when(uidQuery.get()).thenReturn(ApiFutures.immediateFuture(querySnapshot));
        List<QueryDocumentSnapshot> documents = List.of(
                snapshot("old-spo2", readingData("old-spo2", "dev-1", "spo2", "2026-07-04T10:00:00Z")),
                snapshot("heart", readingData("heart", "dev-1", "heartRate", "2026-07-04T12:00:00Z")),
                snapshot("new-spo2", readingData("new-spo2", "dev-1", "spo2", "2026-07-04T11:00:00Z")),
                snapshot("other-device", readingData("other-device", "dev-2", "spo2", "2026-07-04T13:00:00Z")));
        when(querySnapshot.getDocuments()).thenReturn(documents);

        var readings = repository.findByUid(
                UID,
                "dev-1",
                "spo2",
                Instant.parse("2026-07-04T09:00:00Z"),
                Instant.parse("2026-07-04T12:00:00Z"),
                1);

        assertThat(readings).extracting("readingId").containsExactly("new-spo2");
        verify(collection).whereEqualTo("uid", UID);
        verify(uidQuery, never()).whereEqualTo(eq("deviceId"), any());
        verify(uidQuery, never()).whereEqualTo(eq("readingType"), any());
        verify(uidQuery, never()).orderBy(anyString(), any(Query.Direction.class));
        verify(uidQuery, never()).limit(1);
    }

    @Test
    void reportInsightQueriesByUidOnlyThenFiltersReportIdInJava() {
        Firestore firestore = mock(Firestore.class);
        CollectionReference collection = mock(CollectionReference.class);
        Query uidQuery = mock(Query.class);
        QuerySnapshot querySnapshot = mock(QuerySnapshot.class);
        FirestoreReportInsightReadRepository repository = new FirestoreReportInsightReadRepository(firestore);

        when(firestore.collection("reportInsights")).thenReturn(collection);
        when(collection.whereEqualTo("uid", UID)).thenReturn(uidQuery);
        when(uidQuery.get()).thenReturn(ApiFutures.immediateFuture(querySnapshot));
        List<QueryDocumentSnapshot> documents = List.of(
                snapshot("other", insightData("other", "rep-2")),
                snapshot("wanted", insightData("wanted", "rep-1")));
        when(querySnapshot.getDocuments()).thenReturn(documents);

        var insight = repository.findByUidAndReportId(UID, "rep-1");

        assertThat(insight).isPresent();
        assertThat(insight.get().insightId()).isEqualTo("wanted");
        verify(collection).whereEqualTo("uid", UID);
        verify(uidQuery, never()).whereEqualTo(eq("reportId"), any());
    }

    private QueryDocumentSnapshot snapshot(String id, Map<String, Object> data) {
        QueryDocumentSnapshot snapshot = mock(QueryDocumentSnapshot.class);
        when(snapshot.getId()).thenReturn(id);
        when(snapshot.getData()).thenReturn(data);
        return snapshot;
    }

    private Map<String, Object> alertData(String alertId, String createdAt) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("uid", UID);
        data.put("alertId", alertId);
        data.put("title", "Title");
        data.put("message", "Message");
        data.put("severity", "LOW");
        data.put("sourceType", "SYSTEM");
        data.put("status", "UNREAD");
        data.put("createdAt", timestamp(createdAt));
        data.put("updatedAt", timestamp(createdAt));
        return data;
    }

    private Map<String, Object> deviceData(String deviceId, String updatedAt) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("uid", UID);
        data.put("deviceId", deviceId);
        data.put("deviceName", "Device");
        data.put("deviceType", "OXIMETER");
        data.put("connectionSource", "MANUAL_TEST");
        data.put("status", "SYNCED");
        data.put("createdAt", timestamp("2026-07-01T10:00:00Z"));
        data.put("updatedAt", timestamp(updatedAt));
        return data;
    }

    private Map<String, Object> readingData(String readingId, String deviceId, String readingType, String recordedAt) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("uid", UID);
        data.put("readingId", readingId);
        data.put("deviceId", deviceId);
        data.put("deviceName", "Device");
        data.put("readingType", readingType);
        data.put("value", 97.0);
        data.put("unit", "percent");
        data.put("quality", "VALID");
        data.put("source", "MANUAL_TEST");
        data.put("recordedAt", timestamp(recordedAt));
        data.put("receivedAt", timestamp(recordedAt));
        return data;
    }

    private Map<String, Object> insightData(String insightId, String reportId) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("uid", UID);
        data.put("insightId", insightId);
        data.put("reportId", reportId);
        data.put("summary", "Summary");
        data.put("riskLevel", "LOW");
        data.put("generatedAt", timestamp("2026-07-04T12:30:00Z"));
        data.put("updatedAt", timestamp("2026-07-04T12:30:00Z"));
        return data;
    }

    private Timestamp timestamp(String value) {
        Instant instant = Instant.parse(value);
        return Timestamp.ofTimeSecondsAndNanos(instant.getEpochSecond(), instant.getNano());
    }
}
