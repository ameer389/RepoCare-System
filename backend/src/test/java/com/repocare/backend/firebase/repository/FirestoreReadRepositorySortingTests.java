package com.repocare.backend.firebase.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.google.api.core.ApiFutures;
import com.google.cloud.Timestamp;
import com.google.cloud.firestore.CollectionReference;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.Query;
import com.google.cloud.firestore.QueryDocumentSnapshot;
import com.google.cloud.firestore.QuerySnapshot;
import com.repocare.backend.firebase.document.DetectedReportType;
import com.repocare.backend.firebase.document.ReferenceRule;
import com.repocare.backend.firebase.document.ReferenceSource;
import com.repocare.backend.firebase.document.ReportExpectationType;
import com.repocare.backend.firebase.document.ValueComparator;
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
    void medicalReportsReadLegacyReportTypeAsSelectedExpectationWithoutInventingDetectedPanels() {
        Firestore firestore = mock(Firestore.class);
        CollectionReference collection = mock(CollectionReference.class);
        Query uidQuery = mock(Query.class);
        QuerySnapshot querySnapshot = mock(QuerySnapshot.class);
        FirestoreMedicalReportReadRepository repository = new FirestoreMedicalReportReadRepository(firestore);

        when(firestore.collection("medicalReports")).thenReturn(collection);
        when(collection.whereEqualTo("uid", UID)).thenReturn(uidQuery);
        when(uidQuery.get()).thenReturn(ApiFutures.immediateFuture(querySnapshot));
        QueryDocumentSnapshot legacyDocument = snapshot("legacy", Map.of(
                "uid", UID,
                "reportId", "legacy",
                "reportName", "Legacy CBC",
                "reportType", "CBC",
                "status", "COMPLETED",
                "reportDate", "2026-06-19",
                "uploadedAt", timestamp("2026-06-19T13:25:11Z")));
        when(querySnapshot.getDocuments()).thenReturn(List.of(legacyDocument));

        var reports = repository.findByUidOrderByUploadedAtDesc(UID);

        assertThat(reports).hasSize(1);
        assertThat(reports.get(0).selectedReportType()).isEqualTo(ReportExpectationType.CBC);
        assertThat(reports.get(0).detectedReportTypes()).isEmpty();
    }

    @Test
    void medicalReportsPreferSelectedReportTypeOverLegacyReportTypeAndMapLatestFields() {
        Firestore firestore = mock(Firestore.class);
        CollectionReference collection = mock(CollectionReference.class);
        Query uidQuery = mock(Query.class);
        QuerySnapshot querySnapshot = mock(QuerySnapshot.class);
        FirestoreMedicalReportReadRepository repository = new FirestoreMedicalReportReadRepository(firestore);

        when(firestore.collection("medicalReports")).thenReturn(collection);
        when(collection.whereEqualTo("uid", UID)).thenReturn(uidQuery);
        when(uidQuery.get()).thenReturn(ApiFutures.immediateFuture(querySnapshot));
        Map<String, Object> report = reportData("rep-1", "2026-06-20T13:25:11Z");
        report.put("reportType", "CBC");
        report.put("selectedReportType", "MIXED");
        report.put("detectedReportTypes", List.of("LFT", "MIXED", "KFT", "UNKNOWN"));
        report.put("processedAt", timestamp("2026-06-20T13:26:05Z"));
        report.put("fileName", "chemistry.pdf");
        report.put("storagePath", "users/uid-123/reports/rep-1/original");
        report.put("rawExtractedText", "raw");
        report.put("extractionSource", "OCR");
        report.put("ocrProvider", "provider");
        report.put("ocrProviderVersion", "v1");
        report.put("processingAttempt", 2);
        report.put("processingStartedAt", timestamp("2026-06-20T13:25:30Z"));
        report.put("extractionVersion", "extract-v1");
        report.put("createdAt", timestamp("2026-06-20T13:25:11Z"));
        report.put("updatedAt", timestamp("2026-06-20T13:26:05Z"));
        report.put("biomarkers", List.of(
                biomarkerData("EGFR", "Estimated GFR", "KFT", 60.0, "GT", "GTE", "TRUSTED_FALLBACK", ">60", 2),
                biomarkerData("ALT", "Alanine Aminotransferase", "LFT", 32.0, "EQ", "RANGE", "REPORT", "7 - 55", 1)));
        QueryDocumentSnapshot reportDocument = snapshot("rep-1", report);
        when(querySnapshot.getDocuments()).thenReturn(List.of(reportDocument));

        var reports = repository.findByUidOrderByUploadedAtDesc(UID);

        assertThat(reports).hasSize(1);
        var mapped = reports.get(0);
        assertThat(mapped.selectedReportType()).isEqualTo(ReportExpectationType.MIXED);
        assertThat(mapped.detectedReportTypes()).containsExactly(DetectedReportType.LFT, DetectedReportType.KFT);
        assertThat(mapped.fileName()).isEqualTo("chemistry.pdf");
        assertThat(mapped.storagePath()).isEqualTo("users/uid-123/reports/rep-1/original");
        assertThat(mapped.rawExtractedText()).isEqualTo("raw");
        assertThat(mapped.extractionSource()).isEqualTo("OCR");
        assertThat(mapped.ocrProvider()).isEqualTo("provider");
        assertThat(mapped.ocrProviderVersion()).isEqualTo("v1");
        assertThat(mapped.processingAttempt()).isEqualTo(2);
        assertThat(mapped.processingStartedAt()).isEqualTo(Instant.parse("2026-06-20T13:25:30Z"));
        assertThat(mapped.extractionVersion()).isEqualTo("extract-v1");
        assertThat(mapped.createdAt()).isEqualTo(Instant.parse("2026-06-20T13:25:11Z"));
        assertThat(mapped.updatedAt()).isEqualTo(Instant.parse("2026-06-20T13:26:05Z"));
        assertThat(mapped.biomarkers()).extracting("code").containsExactly("ALT", "EGFR");
        assertThat(mapped.biomarkers().get(0).panelType()).isEqualTo(DetectedReportType.LFT);
        assertThat(mapped.biomarkers().get(0).valueComparator()).isEqualTo(ValueComparator.EQ);
        assertThat(mapped.biomarkers().get(0).referenceRule()).isEqualTo(ReferenceRule.RANGE);
        assertThat(mapped.biomarkers().get(0).referenceSource()).isEqualTo(ReferenceSource.REPORT);
        assertThat(mapped.biomarkers().get(0).referenceRangeRaw()).isEqualTo("7 - 55");
        assertThat(mapped.biomarkers().get(0).order()).isEqualTo(1);
        assertThat(mapped.biomarkers().get(1).panelType()).isEqualTo(DetectedReportType.KFT);
        assertThat(mapped.biomarkers().get(1).valueComparator()).isEqualTo(ValueComparator.GT);
        assertThat(mapped.biomarkers().get(1).referenceRule()).isEqualTo(ReferenceRule.GTE);
        assertThat(mapped.biomarkers().get(1).referenceSource()).isEqualTo(ReferenceSource.TRUSTED_FALLBACK);
        assertThat(mapped.biomarkers().get(1).referenceRangeRaw()).isEqualTo(">60");
        assertThat(mapped.biomarkers().get(1).order()).isEqualTo(2);
    }

    @Test
    void mixedIsNotAcceptedAsDetectedPanelType() {
        assertThat(DetectedReportType.fromFirestoreValue("MIXED")).isEmpty();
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
        assertThat(alerts).extracting("reasonCode")
                .containsExactly("PROFILE_INCOMPLETE", "PROFILE_INCOMPLETE");
        verify(collection).whereEqualTo("uid", UID);
        verify(uidQuery, never()).orderBy(anyString(), any(Query.Direction.class));
    }

    @Test
    void alertsExcludeLegacyDocumentsWithoutRequiredReasonCode() {
        Firestore firestore = mock(Firestore.class);
        CollectionReference collection = mock(CollectionReference.class);
        Query uidQuery = mock(Query.class);
        QuerySnapshot querySnapshot = mock(QuerySnapshot.class);
        FirestoreHealthAlertReadRepository repository = new FirestoreHealthAlertReadRepository(firestore);

        when(firestore.collection("healthAlerts")).thenReturn(collection);
        when(collection.whereEqualTo("uid", UID)).thenReturn(uidQuery);
        when(uidQuery.get()).thenReturn(ApiFutures.immediateFuture(querySnapshot));
        Map<String, Object> missingReason = alertData("missing-reason", "2026-07-03T10:00:00Z");
        missingReason.remove("reasonCode");
        Map<String, Object> blankReason = alertData("blank-reason", "2026-07-03T11:00:00Z");
        blankReason.put("reasonCode", "  ");
        QueryDocumentSnapshot missingReasonSnapshot = snapshot("missing-reason", missingReason);
        QueryDocumentSnapshot blankReasonSnapshot = snapshot("blank-reason", blankReason);
        QueryDocumentSnapshot validSnapshot = snapshot(
                "valid", alertData("valid", "2026-07-03T12:00:00Z"));
        when(querySnapshot.getDocuments()).thenReturn(List.of(
                missingReasonSnapshot, blankReasonSnapshot, validSnapshot));

        var alerts = repository.findByUid(UID);

        assertThat(alerts).extracting("alertId").containsExactly("valid");
    }

    @Test
    void alertLookupByUidAndAlertIdUsesUidQueryAndDoesNotExposeLegacyAlert() {
        Firestore firestore = mock(Firestore.class);
        CollectionReference collection = mock(CollectionReference.class);
        Query uidQuery = mock(Query.class);
        QuerySnapshot querySnapshot = mock(QuerySnapshot.class);
        FirestoreHealthAlertReadRepository repository = new FirestoreHealthAlertReadRepository(firestore);

        when(firestore.collection("healthAlerts")).thenReturn(collection);
        when(collection.whereEqualTo("uid", UID)).thenReturn(uidQuery);
        when(uidQuery.get()).thenReturn(ApiFutures.immediateFuture(querySnapshot));
        Map<String, Object> legacy = alertData("legacy", "2026-07-03T10:00:00Z");
        legacy.remove("reasonCode");
        QueryDocumentSnapshot otherSnapshot = snapshot(
                "other", alertData("other", "2026-07-03T11:00:00Z"));
        QueryDocumentSnapshot legacySnapshot = snapshot("legacy", legacy);
        QueryDocumentSnapshot wantedSnapshot = snapshot(
                "wanted", alertData("wanted", "2026-07-03T12:00:00Z"));
        when(querySnapshot.getDocuments()).thenReturn(List.of(otherSnapshot, legacySnapshot, wantedSnapshot));

        assertThat(repository.findByUidAndAlertId(UID, "wanted"))
                .get()
                .extracting("alertId", "reasonCode")
                .containsExactly("wanted", "PROFILE_INCOMPLETE");
        assertThat(repository.findByUidAndAlertId(UID, "legacy")).isEmpty();
        verify(collection, times(2)).whereEqualTo("uid", UID);
        verify(uidQuery, never()).whereEqualTo(eq("alertId"), any());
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

    @Test
    void reportInsightCleanupDeletesOwnedInsightsForReportIdOnly() {
        Firestore firestore = mock(Firestore.class);
        CollectionReference collection = mock(CollectionReference.class);
        Query uidQuery = mock(Query.class);
        QuerySnapshot querySnapshot = mock(QuerySnapshot.class);
        DocumentReference wantedReference = mock(DocumentReference.class);
        DocumentReference otherReference = mock(DocumentReference.class);
        FirestoreReportInsightReadRepository repository = new FirestoreReportInsightReadRepository(firestore);

        when(firestore.collection("reportInsights")).thenReturn(collection);
        when(collection.whereEqualTo("uid", UID)).thenReturn(uidQuery);
        when(uidQuery.get()).thenReturn(ApiFutures.immediateFuture(querySnapshot));
        QueryDocumentSnapshot other = snapshot("other", insightData("other", "rep-2"));
        QueryDocumentSnapshot wanted = snapshot("wanted", insightData("wanted", "rep-1"));
        when(other.getReference()).thenReturn(otherReference);
        when(wanted.getReference()).thenReturn(wantedReference);
        when(wantedReference.delete()).thenReturn(ApiFutures.immediateFuture(null));
        when(querySnapshot.getDocuments()).thenReturn(List.of(other, wanted));

        repository.deleteByUidAndReportId(UID, "rep-1");

        verify(collection).whereEqualTo("uid", UID);
        verify(wantedReference).delete();
        verify(otherReference, never()).delete();
        verify(uidQuery, never()).whereEqualTo(eq("reportId"), any());
    }

    private QueryDocumentSnapshot snapshot(String id, Map<String, Object> data) {
        QueryDocumentSnapshot snapshot = mock(QueryDocumentSnapshot.class);
        when(snapshot.getId()).thenReturn(id);
        when(snapshot.getData()).thenReturn(data);
        return snapshot;
    }

    private Map<String, Object> reportData(String reportId, String uploadedAt) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("uid", UID);
        data.put("reportId", reportId);
        data.put("reportName", "Report");
        data.put("status", "COMPLETED");
        data.put("reportDate", "2026-06-20");
        data.put("uploadedAt", timestamp(uploadedAt));
        return data;
    }

    private Map<String, Object> biomarkerData(
            String code,
            String displayName,
            String panelType,
            Double value,
            String valueComparator,
            String referenceRule,
            String referenceSource,
            String referenceRangeRaw,
            Integer order
    ) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("code", code);
        data.put("displayName", displayName);
        data.put("panelType", panelType);
        data.put("value", value);
        data.put("valueComparator", valueComparator);
        data.put("unit", "mg/dL");
        data.put("referenceMin", 1.0);
        data.put("referenceMax", 2.0);
        data.put("referenceRule", referenceRule);
        data.put("referenceSource", referenceSource);
        data.put("referenceRangeRaw", referenceRangeRaw);
        data.put("flag", "NORMAL");
        data.put("order", order);
        return data;
    }

    private Map<String, Object> alertData(String alertId, String createdAt) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("uid", UID);
        data.put("alertId", alertId);
        data.put("reasonCode", "PROFILE_INCOMPLETE");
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
