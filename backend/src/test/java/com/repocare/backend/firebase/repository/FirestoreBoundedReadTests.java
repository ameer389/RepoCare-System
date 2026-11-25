package com.repocare.backend.firebase.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.google.api.core.ApiFutures;
import com.google.cloud.Timestamp;
import com.google.cloud.firestore.CollectionReference;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import com.repocare.backend.firebase.FirestorePersistenceException;
import com.repocare.backend.firebase.document.ChatSessionDocument;
import com.repocare.backend.firebase.document.DeviceDocument;
import com.repocare.backend.firebase.document.HealthAlertDocument;
import com.repocare.backend.firebase.document.MedicalReportDocument;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** By-ID and existence reads are bounded and return exactly what the full-list reads returned before. */
class FirestoreBoundedReadTests {

    private static final String OWNER = "owner-uid";
    private static final String OTHER = "other-uid";
    private static final String REPORTS = "medicalReports";
    private static final String SESSIONS = "chatSessions";
    private static final String DEVICES = "devices";
    private static final String ALERTS = "healthAlerts";

    // ---- medicalReports: findByUidAndReportId ----

    @Test
    void ownedReportIsOneDocumentReadWithoutAnyQueryEvenWithManyReports() {
        FakeFirestore fake = new FakeFirestore();
        for (int index = 0; index < 60; index++) {
            fake.put(REPORTS, "rep-" + index, report(OWNER, "rep-" + index, "COMPLETED", "2026-07-01T10:00:00Z"));
        }
        var repository = new FirestoreMedicalReportReadRepository(fake.firestore);

        Optional<MedicalReportDocument> report = repository.findByUidAndReportId(OWNER, "rep-42");

        assertThat(report).map(MedicalReportDocument::reportId).contains("rep-42");
        assertThat(report.get().firestoreDocumentId()).isEqualTo("rep-42");
        assertThat(fake.operations).containsExactly("get:medicalReports");
        assertThat(fake.billedReads).isEqualTo(1);
    }

    @Test
    void foreignReportIsNotFoundAndTheFallbackStaysUidScoped() {
        FakeFirestore fake = new FakeFirestore()
                .put(REPORTS, "rep-foreign", report(OTHER, "rep-foreign", "COMPLETED", "2026-07-01T10:00:00Z"));
        var repository = new FirestoreMedicalReportReadRepository(fake.firestore);

        assertThat(repository.findByUidAndReportId(OWNER, "rep-foreign")).isEmpty();
        assertThat(fake.operations).containsExactly("get:medicalReports",
                "query:medicalReports:uid:reportId:limit=1");
        assertThat(fake.billedReads).isEqualTo(2);
        // The owner still reads it.
        assertThat(repository.findByUidAndReportId(OTHER, "rep-foreign")).isPresent();
    }

    @Test
    void foreignReportIsNeverMappedSoAMalformedForeignDocumentCannotFailTheOwner() {
        Map<String, Object> malformed = report(OTHER, "rep-x", "COMPLETED", "2026-07-01T10:00:00Z");
        malformed.put("reportDate", "not-a-date");
        FakeFirestore fake = new FakeFirestore().put(REPORTS, "rep-x", malformed);

        assertThat(new FirestoreMedicalReportReadRepository(fake.firestore).findByUidAndReportId(OWNER, "rep-x")).isEmpty();
    }

    @Test
    void missingReportIsNotFound() {
        FakeFirestore fake = new FakeFirestore();
        var repository = new FirestoreMedicalReportReadRepository(fake.firestore);

        assertThat(repository.findByUidAndReportId(OWNER, "rep-missing")).isEmpty();
        assertThat(fake.billedReads).isEqualTo(2);
    }

    @ParameterizedTest
    @ValueSource(strings = {"UPLOADING", "DELETED", "UNKNOWN"})
    void nonVisibleStatusIsNotFound(String status) {
        FakeFirestore fake = new FakeFirestore()
                .put(REPORTS, "rep-1", report(OWNER, "rep-1", status, "2026-07-01T10:00:00Z"));

        assertThat(new FirestoreMedicalReportReadRepository(fake.firestore).findByUidAndReportId(OWNER, "rep-1")).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"PROCESSING", "COMPLETED", "FAILED", "UNSUPPORTED"})
    void everyApiVisibleStatusIsFound(String status) {
        FakeFirestore fake = new FakeFirestore()
                .put(REPORTS, "rep-1", report(OWNER, "rep-1", status, "2026-07-01T10:00:00Z"));

        assertThat(new FirestoreMedicalReportReadRepository(fake.firestore).findByUidAndReportId(OWNER, "rep-1"))
                .map(MedicalReportDocument::status).contains(status);
    }

    @Test
    void documentWhoseIdDiffersFromItsReportIdIsFoundByTheUidScopedFallback() {
        FakeFirestore fake = new FakeFirestore()
                .put(REPORTS, "auto-doc-id", report(OWNER, "rep-1", "COMPLETED", "2026-07-01T10:00:00Z"));

        var report = new FirestoreMedicalReportReadRepository(fake.firestore).findByUidAndReportId(OWNER, "rep-1");

        assertThat(report).map(MedicalReportDocument::firestoreDocumentId).contains("auto-doc-id");
        assertThat(fake.operations).containsExactly("get:medicalReports", "query:medicalReports:uid:reportId:limit=1");
    }

    @Test
    void legacyDocumentWithoutAReportIdFieldIsFoundByItsDocumentId() {
        Map<String, Object> legacy = report(OWNER, "rep-legacy", "COMPLETED", "2026-07-01T10:00:00Z");
        legacy.remove("reportId");
        FakeFirestore fake = new FakeFirestore().put(REPORTS, "rep-legacy", legacy);

        assertThat(new FirestoreMedicalReportReadRepository(fake.firestore).findByUidAndReportId(OWNER, "rep-legacy"))
                .map(MedicalReportDocument::reportId).contains("rep-legacy");
        assertThat(fake.operations).containsExactly("get:medicalReports");
    }

    @ParameterizedTest
    @ValueSource(strings = {"a/b", "x/medicalReports/rep-1", ".", "..", "__name__"})
    void identifiersThatAreNotASingleDocumentIdNeverReachDocumentLookup(String reportId) {
        FakeFirestore fake = new FakeFirestore()
                .put(REPORTS, "rep-1", report(OWNER, "rep-1", "COMPLETED", "2026-07-01T10:00:00Z"));

        assertThat(new FirestoreMedicalReportReadRepository(fake.firestore).findByUidAndReportId(OWNER, reportId)).isEmpty();
        assertThat(fake.operations).containsExactly("query:medicalReports:uid:reportId:limit=1");
    }

    @Test
    void blankInputsReadNothing() {
        FakeFirestore fake = new FakeFirestore();
        var repository = new FirestoreMedicalReportReadRepository(fake.firestore);

        assertThat(repository.findByUidAndReportId(OWNER, " ")).isEmpty();
        assertThat(repository.findByUidAndReportId(null, "rep-1")).isEmpty();
        assertThat(repository.findByUidAndReportId(OWNER, null)).isEmpty();
        assertThat(fake.operations).isEmpty();
    }

    @Test
    void byIdReturnsExactlyWhatTheFullListLookupReturned() {
        FakeFirestore fake = mixedReports();
        var repository = new FirestoreMedicalReportReadRepository(fake.firestore);
        List<String> ids = List.of("rep-a", "rep-b", "rep-c", "rep-uploading", "rep-foreign", "rep-moved", "rep-legacy",
                "auto-1", "rep-missing", "a/b");

        for (String uid : List.of(OWNER, OTHER)) {
            for (String id : ids) {
                Optional<MedicalReportDocument> before = repository.findByUidOrderByUploadedAtDesc(uid).stream()
                        .filter(report -> id.equals(report.reportId()))
                        .findFirst();
                assertThat(repository.findByUidAndReportId(uid, id)).as("uid=%s id=%s", uid, id).isEqualTo(before);
            }
        }
    }

    @Test
    void readFailureIsASanitizedPersistenceError() {
        Firestore firestore = mock(Firestore.class);
        CollectionReference collection = mock(CollectionReference.class);
        DocumentReference reference = mock(DocumentReference.class);
        when(firestore.collection(REPORTS)).thenReturn(collection);
        when(collection.document("rep-secret")).thenReturn(reference);
        when(reference.get()).thenReturn(ApiFutures.<DocumentSnapshot>immediateFailedFuture(
                new IllegalStateException("backend detail rep-secret")));

        assertThatThrownBy(() -> new FirestoreMedicalReportReadRepository(firestore).findByUidAndReportId(OWNER, "rep-secret"))
                .isInstanceOf(FirestorePersistenceException.class)
                .hasMessage("Failed to read medical report.")
                .hasCauseInstanceOf(ExecutionException.class);
    }

    // ---- medicalReports: findByUidAndReportIds ----

    @Test
    void reportsByIdsAreOneBatchedReadAndMatchTheSingleIdLookups() {
        FakeFirestore fake = mixedReports();
        var repository = new FirestoreMedicalReportReadRepository(fake.firestore);
        List<String> ids = List.of("rep-a", "rep-c", "rep-a", "rep-foreign", "rep-uploading", "rep-missing", "rep-legacy");

        fake.resetCounters();
        List<MedicalReportDocument> reports = repository.findByUidAndReportIds(OWNER, ids);

        assertThat(reports).extracting(MedicalReportDocument::reportId)
                .containsExactlyInAnyOrder("rep-a", "rep-c", "rep-legacy");
        assertThat(fake.operations.get(0)).isEqualTo("getAll:6");
        // Unmatched IDs take the same UID-scoped fallback as the single-ID read.
        assertThat(fake.operations.subList(1, fake.operations.size()))
                .containsOnly("query:medicalReports:uid:reportId:limit=1").hasSize(3);
        List<MedicalReportDocument> singly = new ArrayList<>();
        for (String id : List.of("rep-a", "rep-c", "rep-foreign", "rep-uploading", "rep-missing", "rep-legacy")) {
            repository.findByUidAndReportId(OWNER, id).ifPresent(singly::add);
        }
        assertThat(reports).containsExactlyInAnyOrderElementsOf(singly);
    }

    @Test
    void reportsByIdsWithNoIdsReadNothing() {
        FakeFirestore fake = new FakeFirestore();
        var repository = new FirestoreMedicalReportReadRepository(fake.firestore);

        assertThat(repository.findByUidAndReportIds(OWNER, List.of())).isEmpty();
        assertThat(repository.findByUidAndReportIds(OWNER, java.util.Arrays.asList(null, " "))).isEmpty();
        assertThat(fake.operations).isEmpty();
    }

    // ---- medicalReports: existsCompletedByUid ----

    @Test
    void completedReportExistenceReadsAtMostOneDocument() {
        FakeFirestore fake = mixedReports();
        var repository = new FirestoreMedicalReportReadRepository(fake.firestore);
        fake.resetCounters();

        assertThat(repository.existsCompletedByUid(OWNER)).isTrue();
        assertThat(fake.operations).containsExactly("query:medicalReports:uid:status:limit=1");
        assertThat(fake.billedReads).isEqualTo(1);
    }

    @Test
    void completedReportExistenceIgnoresOtherUsersAndOtherStatuses() {
        FakeFirestore fake = new FakeFirestore()
                .put(REPORTS, "rep-1", report(OWNER, "rep-1", "FAILED", "2026-07-01T10:00:00Z"))
                .put(REPORTS, "rep-2", report(OWNER, "rep-2", "PROCESSING", "2026-07-02T10:00:00Z"))
                .put(REPORTS, "rep-3", report(OTHER, "rep-3", "COMPLETED", "2026-07-03T10:00:00Z"));
        var repository = new FirestoreMedicalReportReadRepository(fake.firestore);

        assertThat(repository.existsCompletedByUid(OWNER)).isFalse();
        assertThat(repository.existsCompletedByUid(OTHER)).isTrue();
        // Same answer as the previous full-list check.
        for (String uid : List.of(OWNER, OTHER)) {
            assertThat(repository.existsCompletedByUid(uid)).isEqualTo(repository.findByUidOrderByUploadedAtDesc(uid)
                    .stream().anyMatch(report -> uid.equals(report.uid()) && "COMPLETED".equals(report.status())));
        }
    }

    @Test
    void listReadIsUnchangedAndStillReturnsEveryVisibleReportNewestFirst() {
        FakeFirestore fake = mixedReports();
        var repository = new FirestoreMedicalReportReadRepository(fake.firestore);

        assertThat(repository.findByUidOrderByUploadedAtDesc(OWNER)).extracting(MedicalReportDocument::reportId)
                .containsExactly("rep-c", "rep-moved", "rep-b", "rep-legacy", "rep-a");
    }

    @Test
    void listReadProjectsAwayExtractedTextButKeepsEveryOtherField() {
        Map<String, Object> stored = report(OWNER, "rep-1", "COMPLETED", "2026-07-01T10:00:00Z");
        stored.put("rawExtractedText", "HGB 14.2 g/dL ... full page text");
        stored.put("storagePath", "users/owner-uid/reports/rep-1/original");
        stored.put("fileName", "cbc.pdf");
        stored.put("processingAttempt", 2);
        stored.put("biomarkers", List.of(Map.of("code", "HGB", "panelType", "CBC", "value", 14.2, "order", 1)));
        FakeFirestore fake = new FakeFirestore().put(REPORTS, "rep-1", stored);
        var repository = new FirestoreMedicalReportReadRepository(fake.firestore);

        MedicalReportDocument listed = repository.findByUidOrderByUploadedAtDesc(OWNER).get(0);
        MedicalReportDocument byId = repository.findByUidAndReportId(OWNER, "rep-1").orElseThrow();

        assertThat(fake.operations).contains("query:medicalReports:uid:select");
        assertThat(listed.rawExtractedText()).isNull();
        assertThat(byId.rawExtractedText()).isEqualTo("HGB 14.2 g/dL ... full page text");
        assertThat(listed).usingRecursiveComparison().ignoringFields("rawExtractedText").isEqualTo(byId);
        assertThat(List.of(FirestoreMedicalReportReadRepository.LIST_FIELDS)).doesNotContain("rawExtractedText");
    }

    // ---- healthAlerts: findByUidAndAlertId ----

    @Test
    void ownedAlertIsOneDocumentReadWithoutAnyQueryEvenWithManyAlerts() {
        FakeFirestore fake = new FakeFirestore();
        for (int index = 0; index < 40; index++) {
            fake.put(ALERTS, "alert_" + index, alert(OWNER, "alert_" + index, "ABNORMAL_BIOMARKER"));
        }
        var repository = new FirestoreHealthAlertReadRepository(fake.firestore);

        assertThat(repository.findByUidAndAlertId(OWNER, "alert_7")).map(HealthAlertDocument::alertId)
                .contains("alert_7");
        assertThat(fake.operations).containsExactly("get:healthAlerts");
        assertThat(fake.billedReads).isEqualTo(1);
    }

    @Test
    void foreignLegacyOrMissingAlertIsNotFoundAndTheFallbackStaysUidScoped() {
        FakeFirestore fake = new FakeFirestore()
                .put(ALERTS, "alert_foreign", alert(OTHER, "alert_foreign", "ABNORMAL_BIOMARKER"))
                .put(ALERTS, "alert_legacy", alert(OWNER, "alert_legacy", null));
        var repository = new FirestoreHealthAlertReadRepository(fake.firestore);

        assertThat(repository.findByUidAndAlertId(OWNER, "alert_foreign")).isEmpty();
        assertThat(repository.findByUidAndAlertId(OWNER, "alert_legacy")).isEmpty();
        assertThat(repository.findByUidAndAlertId(OWNER, "alert_missing")).isEmpty();
        assertThat(repository.findByUidAndAlertId(OWNER, "a/b")).isEmpty();
        assertThat(repository.findByUidAndAlertId(OWNER, " ")).isEmpty();
        assertThat(fake.operations).allMatch(operation -> operation.equals("get:healthAlerts")
                || operation.equals("query:healthAlerts:uid:alertId:limit=1"));
        assertThat(repository.findByUidAndAlertId(OTHER, "alert_foreign")).isPresent();
    }

    @Test
    void alertWhoseDocumentIdDiffersIsFoundByTheUidScopedFallbackAndMatchesTheListLookup() {
        FakeFirestore fake = new FakeFirestore()
                .put(ALERTS, "auto-9", alert(OWNER, "alert_moved", "REPORT_UNSUPPORTED"));
        var repository = new FirestoreHealthAlertReadRepository(fake.firestore);

        HealthAlertDocument found = repository.findByUidAndAlertId(OWNER, "alert_moved").orElseThrow();

        assertThat(found.firestoreDocumentId()).isEqualTo("auto-9");
        assertThat(found).isEqualTo(repository.findByUid(OWNER).stream()
                .filter(alert -> alert.alertId().equals("alert_moved")).findFirst().orElseThrow());
    }

    @Test
    void sourceCleanupReadsOnlyThatSourcesAlerts() {
        FakeFirestore fake = new FakeFirestore();
        for (int index = 0; index < 30; index++) {
            Map<String, Object> other = alert(OWNER, "alert_other_" + index, "ABNORMAL_BIOMARKER");
            other.put("sourceId", "rep-other-" + index);
            fake.put(ALERTS, "alert_other_" + index, other);
        }
        fake.put(ALERTS, "alert_target", alert(OWNER, "alert_target", "REPORT_PROCESSING_FAILED"));
        var repository = new FirestoreHealthAlertWriteRepository(fake.firestore);

        try {
            repository.deleteByUidAndSourceExceptReasonCodes(OWNER, "MEDICAL_REPORT", "rep-1", java.util.Set.of());
        } catch (RuntimeException ignored) {
            // The read-path fake does not implement deletes; only the query shape and read count matter here.
        }

        assertThat(fake.operations).containsExactly("query:healthAlerts:uid:sourceType:sourceId");
        assertThat(fake.billedReads).isEqualTo(1);
    }

    // ---- chatSessions: findByUidAndSessionId ----

    @Test
    void ownedSessionIsOneDocumentReadWithoutAnyQueryEvenWithManySessions() {
        FakeFirestore fake = new FakeFirestore();
        for (int index = 0; index < 40; index++) {
            fake.put(SESSIONS, "s-" + index, session(OWNER, "s-" + index, "2026-07-04T12:00:00Z"));
        }
        var repository = new FirestoreChatSessionRepository(fake.firestore);

        var session = repository.findByUidAndSessionId(OWNER, "s-7");

        assertThat(session).map(ChatSessionDocument::sessionId).contains("s-7");
        assertThat(session.get().firestoreDocumentId()).isEqualTo("s-7");
        assertThat(fake.operations).containsExactly("get:chatSessions");
        assertThat(fake.billedReads).isEqualTo(1);
    }

    @Test
    void foreignOrMissingSessionIsNotFound() {
        FakeFirestore fake = new FakeFirestore().put(SESSIONS, "s-foreign", session(OTHER, "s-foreign", "2026-07-04T12:00:00Z"));
        var repository = new FirestoreChatSessionRepository(fake.firestore);

        assertThat(repository.findByUidAndSessionId(OWNER, "s-foreign")).isEmpty();
        assertThat(repository.findByUidAndSessionId(OWNER, "s-missing")).isEmpty();
        assertThat(fake.operations).containsExactly("get:chatSessions", "query:chatSessions:uid:sessionId:limit=1",
                "get:chatSessions", "query:chatSessions:uid:sessionId:limit=1");
        assertThat(repository.findByUidAndSessionId(OTHER, "s-foreign")).isPresent();
    }

    @Test
    void sessionWhoseIdDiffersOrWhoseSessionIdFieldIsMissingIsStillFound() {
        Map<String, Object> legacy = session(OWNER, "ignored", "2026-07-04T12:00:00Z");
        legacy.remove("sessionId");
        FakeFirestore fake = new FakeFirestore()
                .put(SESSIONS, "auto-doc", session(OWNER, "s-1", "2026-07-04T12:00:00Z"))
                .put(SESSIONS, "s-legacy", legacy);
        var repository = new FirestoreChatSessionRepository(fake.firestore);

        assertThat(repository.findByUidAndSessionId(OWNER, "s-1")).map(ChatSessionDocument::firestoreDocumentId)
                .contains("auto-doc");
        assertThat(repository.findByUidAndSessionId(OWNER, "s-legacy")).map(ChatSessionDocument::sessionId)
                .contains("s-legacy");
    }

    @Test
    void sessionByIdReturnsExactlyWhatTheFullListLookupReturned() {
        Map<String, Object> legacy = session(OWNER, "ignored", "2026-07-04T09:00:00Z");
        legacy.remove("sessionId");
        FakeFirestore fake = new FakeFirestore()
                .put(SESSIONS, "s-1", session(OWNER, "s-1", "2026-07-04T12:00:00Z"))
                .put(SESSIONS, "s-2", session(OWNER, "s-2", "2026-07-04T13:00:00Z"))
                .put(SESSIONS, "auto-doc", session(OWNER, "s-moved", "2026-07-04T11:00:00Z"))
                .put(SESSIONS, "s-legacy", legacy)
                .put(SESSIONS, "s-foreign", session(OTHER, "s-foreign", "2026-07-04T10:00:00Z"));
        var repository = new FirestoreChatSessionRepository(fake.firestore);

        for (String uid : List.of(OWNER, OTHER)) {
            for (String id : List.of("s-1", "s-2", "s-moved", "auto-doc", "s-legacy", "s-foreign", "s-missing", "x/y")) {
                Optional<ChatSessionDocument> before = repository.findByUidOrderByUpdatedAtDesc(uid).stream()
                        .filter(session -> id.equals(session.sessionId()))
                        .findFirst();
                assertThat(repository.findByUidAndSessionId(uid, id)).as("uid=%s id=%s", uid, id).isEqualTo(before);
            }
        }
    }

    @Test
    void sessionReadFailureIsASanitizedPersistenceError() {
        Firestore firestore = mock(Firestore.class);
        CollectionReference collection = mock(CollectionReference.class);
        DocumentReference reference = mock(DocumentReference.class);
        when(firestore.collection(SESSIONS)).thenReturn(collection);
        when(collection.document(anyString())).thenReturn(reference);
        when(reference.get()).thenReturn(ApiFutures.<DocumentSnapshot>immediateFailedFuture(new IllegalStateException("x")));

        assertThatThrownBy(() -> new FirestoreChatSessionRepository(firestore).findByUidAndSessionId(OWNER, "s-1"))
                .isInstanceOf(FirestorePersistenceException.class)
                .hasMessage("Failed to read chat session.");
        verify(collection, never()).whereEqualTo(anyString(), any());
    }

    // ---- devices: findByUidAndDeviceId ----

    @Test
    void ownedDeviceIsOneDocumentReadWithoutAnyQueryEvenWithManyDevices() {
        FakeFirestore fake = new FakeFirestore();
        for (int index = 0; index < 30; index++) {
            fake.put(DEVICES, "dev_" + index, device(OWNER, "dev_" + index, "OXIMETER", "MANUAL_TEST", "2026-07-04T12:00:00Z"));
        }
        var repository = new FirestoreDeviceReadRepository(fake.firestore);

        var device = repository.findByUidAndDeviceId(OWNER, "dev_17");

        assertThat(device).map(DeviceDocument::deviceId).contains("dev_17");
        assertThat(device.get().firestoreDocumentId()).isEqualTo("dev_17");
        assertThat(fake.operations).containsExactly("get:devices");
        assertThat(fake.billedReads).isEqualTo(1);
    }

    @Test
    void foreignOrMissingDeviceIsNotFoundAndTheFallbackStaysUidScoped() {
        FakeFirestore fake = new FakeFirestore()
                .put(DEVICES, "dev_foreign", device(OTHER, "dev_foreign", "OXIMETER", "MANUAL_TEST", "2026-07-04T12:00:00Z"));
        var repository = new FirestoreDeviceReadRepository(fake.firestore);

        assertThat(repository.findByUidAndDeviceId(OWNER, "dev_foreign")).isEmpty();
        assertThat(repository.findByUidAndDeviceId(OWNER, "dev_missing")).isEmpty();
        assertThat(fake.operations).containsExactly("get:devices", "query:devices:uid:deviceId:limit=1",
                "get:devices", "query:devices:uid:deviceId:limit=1");
        assertThat(repository.findByUidAndDeviceId(OTHER, "dev_foreign")).isPresent();
    }

    @Test
    void foreignDeviceIsNeverMapped() {
        Map<String, Object> malformed = device(OTHER, "dev_x", "OXIMETER", "MANUAL_TEST", "2026-07-04T12:00:00Z");
        malformed.put("updatedAt", "not-a-timestamp");
        FakeFirestore fake = new FakeFirestore().put(DEVICES, "dev_x", malformed);

        assertThat(new FirestoreDeviceReadRepository(fake.firestore).findByUidAndDeviceId(OWNER, "dev_x")).isEmpty();
    }

    @Test
    void deviceByIdReturnsExactlyWhatTheFullListLookupReturned() {
        Map<String, Object> legacy = device(OWNER, "ignored", "OXIMETER", "MANUAL_TEST", "2026-07-02T12:00:00Z");
        legacy.remove("deviceId");
        FakeFirestore fake = new FakeFirestore()
                .put(DEVICES, "dev_1", device(OWNER, "dev_1", "REPOCARE_BAND", "FLUTTER_BLE", "2026-07-04T12:00:00Z"))
                .put(DEVICES, "auto-doc", device(OWNER, "dev_moved", "OXIMETER", "RASPBERRY_PI_GATEWAY", "2026-07-03T12:00:00Z"))
                .put(DEVICES, "dev_legacy", legacy)
                .put(DEVICES, "dev_foreign", device(OTHER, "dev_foreign", "OXIMETER", "MANUAL_TEST", "2026-07-01T12:00:00Z"));
        var repository = new FirestoreDeviceReadRepository(fake.firestore);

        for (String uid : List.of(OWNER, OTHER)) {
            for (String id : List.of("dev_1", "dev_moved", "auto-doc", "dev_legacy", "dev_foreign", "dev_missing", "a/b")) {
                Optional<DeviceDocument> before = repository.findByUidOrderByUpdatedAtDesc(uid).stream()
                        .filter(device -> id.equals(device.deviceId()))
                        .findFirst();
                assertThat(repository.findByUidAndDeviceId(uid, id)).as("uid=%s id=%s", uid, id).isEqualTo(before);
            }
        }
        // The list read is unchanged: every device of the user, updatedAt DESC.
        assertThat(repository.findByUidOrderByUpdatedAtDesc(OWNER)).extracting(DeviceDocument::deviceId)
                .containsExactly("dev_1", "dev_moved", "dev_legacy");
    }

    // ---- devices: existsByUidAndDeviceTypeAndConnectionSource ----

    @Test
    void deviceRegistrationCheckReadsAtMostOneDocumentAndMatchesTheListAnswer() {
        FakeFirestore fake = new FakeFirestore()
                .put(DEVICES, "dev_1", device(OWNER, "dev_1", "REPOCARE_BAND", "FLUTTER_BLE", "2026-07-04T12:00:00Z"))
                .put(DEVICES, "dev_2", device(OWNER, "dev_2", "OXIMETER", "RASPBERRY_PI_GATEWAY", "2026-07-03T12:00:00Z"))
                .put(DEVICES, "dev_3", device(OTHER, "dev_3", "OXIMETER", "FLUTTER_BLE", "2026-07-02T12:00:00Z"));
        var repository = new FirestoreDeviceReadRepository(fake.firestore);

        assertThat(repository.existsByUidAndDeviceTypeAndConnectionSource(OWNER, "REPOCARE_BAND", "FLUTTER_BLE")).isTrue();
        assertThat(fake.operations).containsExactly("query:devices:uid:deviceType:connectionSource:limit=1");
        assertThat(fake.billedReads).isEqualTo(1);

        List<String[]> pairs = List.of(new String[] {"REPOCARE_BAND", "FLUTTER_BLE"},
                new String[] {"OXIMETER", "FLUTTER_BLE"}, new String[] {"OXIMETER", "RASPBERRY_PI_GATEWAY"},
                new String[] {"REPOCARE_BAND", "MANUAL_TEST"});
        for (String uid : List.of(OWNER, OTHER)) {
            for (String[] pair : pairs) {
                boolean before = repository.findByUidOrderByUpdatedAtDesc(uid).stream()
                        .anyMatch(device -> pair[0].equals(device.deviceType()) && pair[1].equals(device.connectionSource()));
                assertThat(repository.existsByUidAndDeviceTypeAndConnectionSource(uid, pair[0], pair[1]))
                        .as("uid=%s %s/%s", uid, pair[0], pair[1]).isEqualTo(before);
            }
        }
    }

    // ---- fixtures ----

    private static Map<String, Object> device(String uid, String deviceId, String type, String source, String updatedAt) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("uid", uid);
        data.put("deviceId", deviceId);
        data.put("deviceName", "Device");
        data.put("deviceType", type);
        data.put("connectionSource", source);
        data.put("status", "CONNECTED");
        data.put("createdAt", timestamp("2026-07-01T10:00:00Z"));
        data.put("updatedAt", timestamp(updatedAt));
        return data;
    }

    /**
     * Owner: rep-a (oldest), rep-legacy (no reportId field), rep-b, rep-moved (document ID auto-1), rep-c (newest),
     * rep-uploading (internal status). Other user: rep-foreign.
     */
    private FakeFirestore mixedReports() {
        Map<String, Object> legacy = report(OWNER, "rep-legacy", "FAILED", "2026-07-02T10:00:00Z");
        legacy.remove("reportId");
        return new FakeFirestore()
                .put(REPORTS, "rep-a", report(OWNER, "rep-a", "COMPLETED", "2026-07-01T10:00:00Z"))
                .put(REPORTS, "rep-legacy", legacy)
                .put(REPORTS, "rep-b", report(OWNER, "rep-b", "PROCESSING", "2026-07-03T10:00:00Z"))
                .put(REPORTS, "auto-1", report(OWNER, "rep-moved", "UNSUPPORTED", "2026-07-04T10:00:00Z"))
                .put(REPORTS, "rep-c", report(OWNER, "rep-c", "COMPLETED", "2026-07-05T10:00:00Z"))
                .put(REPORTS, "rep-uploading", report(OWNER, "rep-uploading", "UPLOADING", "2026-07-06T10:00:00Z"))
                .put(REPORTS, "rep-foreign", report(OTHER, "rep-foreign", "COMPLETED", "2026-07-07T10:00:00Z"));
    }

    private static Map<String, Object> alert(String uid, String alertId, String reasonCode) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("uid", uid);
        data.put("alertId", alertId);
        data.put("reasonCode", reasonCode);
        data.put("title", "Title");
        data.put("message", "Message");
        data.put("severity", "MEDIUM");
        data.put("sourceType", "MEDICAL_REPORT");
        data.put("sourceId", "rep-1");
        data.put("status", "UNREAD");
        data.put("createdAt", timestamp("2026-07-01T10:00:00Z"));
        data.put("updatedAt", timestamp("2026-07-01T10:00:00Z"));
        return data;
    }

    private static Map<String, Object> report(String uid, String reportId, String status, String uploadedAt) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("uid", uid);
        data.put("reportId", reportId);
        data.put("reportName", "Report");
        data.put("selectedReportType", "CBC");
        data.put("status", status);
        data.put("reportDate", "2026-06-30");
        data.put("uploadedAt", timestamp(uploadedAt));
        data.put("biomarkers", List.of());
        return data;
    }

    private static Map<String, Object> session(String uid, String sessionId, String updatedAt) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("uid", uid);
        data.put("sessionId", sessionId);
        data.put("title", "Chat");
        data.put("createdAt", timestamp("2026-07-04T08:00:00Z"));
        data.put("updatedAt", timestamp(updatedAt));
        data.put("messages", Stream.of(Map.<String, Object>of("messageId", "m1", "role", "USER", "content", "Hi",
                "createdAt", timestamp(updatedAt))).toList());
        data.put("contextReferences", List.of());
        return data;
    }

    private static Timestamp timestamp(String value) {
        Instant instant = Instant.parse(value);
        return Timestamp.ofTimeSecondsAndNanos(instant.getEpochSecond(), instant.getNano());
    }
}
