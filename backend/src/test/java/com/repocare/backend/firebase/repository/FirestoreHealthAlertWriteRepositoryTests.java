package com.repocare.backend.firebase.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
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
import com.google.cloud.firestore.Query;
import com.google.cloud.firestore.QueryDocumentSnapshot;
import com.google.cloud.firestore.QuerySnapshot;
import com.google.cloud.firestore.Transaction;
import com.google.cloud.firestore.WriteResult;
import com.repocare.backend.firebase.document.HealthAlertDocument;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class FirestoreHealthAlertWriteRepositoryTests {

    private static final Instant NOW = Instant.parse("2026-09-20T12:00:00Z");

    @Test
    @SuppressWarnings("unchecked")
    void createIfAbsentAtomicallyPersistsFullUnreadAlertShape() {
        Firestore firestore = mock(Firestore.class);
        CollectionReference collection = mock(CollectionReference.class);
        DocumentReference document = mock(DocumentReference.class);
        DocumentSnapshot snapshot = mock(DocumentSnapshot.class);
        Transaction transaction = mock(Transaction.class);
        when(firestore.collection("healthAlerts")).thenReturn(collection);
        when(collection.document("alert-deterministic")).thenReturn(document);
        when(transaction.get(document)).thenReturn(ApiFutures.immediateFuture(snapshot));
        when(snapshot.exists()).thenReturn(false);
        when(firestore.runTransaction(any())).thenAnswer(invocation -> {
            Transaction.Function<Boolean> function = invocation.getArgument(0);
            return ApiFutures.immediateFuture(function.updateCallback(transaction));
        });
        FirestoreHealthAlertWriteRepository repository = new FirestoreHealthAlertWriteRepository(firestore);

        boolean created = repository.createIfAbsent(alert());

        assertThat(created).isTrue();
        ArgumentCaptor<Map<String, Object>> data = ArgumentCaptor.forClass(Map.class);
        verify(transaction).set(org.mockito.ArgumentMatchers.eq(document), data.capture());
        assertThat(data.getValue())
                .containsEntry("uid", "uid-1")
                .containsEntry("alertId", "alert-deterministic")
                .containsEntry("reasonCode", "REPORT_PROCESSING_FAILED")
                .containsEntry("sourceType", "MEDICAL_REPORT")
                .containsEntry("sourceId", "rep-1")
                .containsEntry("status", "UNREAD")
                .containsEntry("readAt", null)
                .containsEntry("dismissedAt", null);
    }

    @Test
    void createIfAbsentDoesNotOverwriteExistingDedupIdentity() {
        Firestore firestore = mock(Firestore.class);
        CollectionReference collection = mock(CollectionReference.class);
        DocumentReference document = mock(DocumentReference.class);
        DocumentSnapshot snapshot = mock(DocumentSnapshot.class);
        Transaction transaction = mock(Transaction.class);
        when(firestore.collection("healthAlerts")).thenReturn(collection);
        when(collection.document("alert-deterministic")).thenReturn(document);
        when(transaction.get(document)).thenReturn(ApiFutures.immediateFuture(snapshot));
        when(snapshot.exists()).thenReturn(true);
        when(firestore.runTransaction(any())).thenAnswer(invocation -> {
            @SuppressWarnings("unchecked")
            Transaction.Function<Boolean> function = invocation.getArgument(0);
            return ApiFutures.immediateFuture(function.updateCallback(transaction));
        });
        FirestoreHealthAlertWriteRepository repository = new FirestoreHealthAlertWriteRepository(firestore);

        assertThat(repository.createIfAbsent(alert())).isFalse();

        verify(transaction, never()).set(org.mockito.ArgumentMatchers.eq(document), any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void updateStatusWritesOnlyLifecycleFieldsInsideOneTransaction() {
        TransactionFixture fixture = new TransactionFixture(storedAlert("uid-1", "REPORT_PROCESSING_FAILED", "UNREAD"));

        AlertStatusUpdate update = fixture.repository.updateStatus("doc-alert-1", "uid-1", current ->
                AlertStatusUpdate.updated(withStatus(current, "READ", NOW, null, NOW)));

        assertThat(update.result()).isEqualTo(AlertStatusUpdate.Result.UPDATED);
        assertThat(update.alert().status()).isEqualTo("READ");
        ArgumentCaptor<Map<String, Object>> updates = ArgumentCaptor.forClass(Map.class);
        verify(fixture.transaction).update(org.mockito.ArgumentMatchers.eq(fixture.document), updates.capture());
        Map<String, Object> expected = new LinkedHashMap<>();
        expected.put("status", "READ");
        expected.put("readAt", timestamp(NOW));
        expected.put("dismissedAt", null);
        expected.put("updatedAt", timestamp(NOW));
        assertThat(updates.getValue()).containsExactlyInAnyOrderEntriesOf(expected);
        verify(fixture.document, never()).update(any(Map.class));
    }

    @Test
    void updateStatusPassesTheStateReadInsideTheTransactionAndDoesNotWriteWhenUnchangedOrRejected() {
        TransactionFixture fixture = new TransactionFixture(storedAlert("uid-1", "ABNORMAL_BIOMARKER", "DISMISSED"));
        List<String> seen = new java.util.ArrayList<>();

        AlertStatusUpdate rejected = fixture.repository.updateStatus("doc-alert-1", "uid-1", current -> {
            seen.add(current.status());
            return AlertStatusUpdate.rejected(current);
        });
        AlertStatusUpdate unchanged = fixture.repository.updateStatus("doc-alert-1", "uid-1", AlertStatusUpdate::unchanged);

        assertThat(seen).containsExactly("DISMISSED");
        assertThat(rejected.result()).isEqualTo(AlertStatusUpdate.Result.REJECTED);
        assertThat(unchanged.result()).isEqualTo(AlertStatusUpdate.Result.UNCHANGED);
        verify(fixture.transaction, never()).update(any(DocumentReference.class), any(Map.class));
    }

    @Test
    void updateStatusIsNotFoundForMissingForeignOrLegacyAlertWithoutCallingTheTransition() {
        for (Map<String, Object> stored : java.util.Arrays.asList(
                null,
                storedAlert("other-uid", "ABNORMAL_BIOMARKER", "UNREAD"),
                storedAlert("uid-1", null, "UNREAD"))) {
            TransactionFixture fixture = new TransactionFixture(stored);

            AlertStatusUpdate update = fixture.repository.updateStatus("doc-alert-1", "uid-1", current -> {
                throw new AssertionError("transition must not run");
            });

            assertThat(update.result()).isEqualTo(AlertStatusUpdate.Result.NOT_FOUND);
            verify(fixture.transaction, never()).update(any(DocumentReference.class), any(Map.class));
        }
        FirestoreHealthAlertWriteRepository repository = new FirestoreHealthAlertWriteRepository(mock(Firestore.class));
        assertThat(repository.updateStatus("a/b", "uid-1", AlertStatusUpdate::unchanged).result())
                .isEqualTo(AlertStatusUpdate.Result.NOT_FOUND);
    }

    @Test
    void cleanupQueriesOnlyTheSourceAlertsAndDeletesOnlyMatchingUnretainedReasons() {
        Firestore firestore = mock(Firestore.class);
        CollectionReference collection = mock(CollectionReference.class);
        Query uidQuery = mock(Query.class);
        Query sourceTypeQuery = mock(Query.class);
        Query sourceQuery = mock(Query.class);
        QuerySnapshot queryResult = mock(QuerySnapshot.class);
        when(firestore.collection("healthAlerts")).thenReturn(collection);
        when(collection.whereEqualTo("uid", "uid-1")).thenReturn(uidQuery);
        when(uidQuery.whereEqualTo("sourceType", "MEDICAL_REPORT")).thenReturn(sourceTypeQuery);
        when(sourceTypeQuery.whereEqualTo("sourceId", "rep-1")).thenReturn(sourceQuery);
        when(sourceQuery.get()).thenReturn(ApiFutures.immediateFuture(queryResult));

        QueryDocumentSnapshot staleFailure = snapshot(
                Map.of("uid", "uid-1", "sourceType", "MEDICAL_REPORT", "sourceId", "rep-1",
                        "reasonCode", "REPORT_PROCESSING_FAILED"));
        QueryDocumentSnapshot retainedAbnormal = snapshot(
                Map.of("uid", "uid-1", "sourceType", "MEDICAL_REPORT", "sourceId", "rep-1",
                        "reasonCode", "ABNORMAL_BIOMARKER"));
        QueryDocumentSnapshot otherReport = snapshot(
                Map.of("uid", "uid-1", "sourceType", "MEDICAL_REPORT", "sourceId", "rep-2",
                        "reasonCode", "REPORT_PROCESSING_FAILED"));
        QueryDocumentSnapshot otherSource = snapshot(
                Map.of("uid", "uid-1", "sourceType", "DEVICE", "sourceId", "rep-1", "reasonCode", "DEVICE_DISCONNECTED"));
        QueryDocumentSnapshot otherUser = snapshot(
                Map.of("uid", "uid-2", "sourceType", "MEDICAL_REPORT", "sourceId", "rep-1",
                        "reasonCode", "REPORT_PROCESSING_FAILED"));
        Map<String, Object> legacyData = new LinkedHashMap<>();
        legacyData.put("uid", "uid-1");
        legacyData.put("sourceType", "MEDICAL_REPORT");
        legacyData.put("sourceId", "rep-1");
        legacyData.put("reasonCode", null);
        QueryDocumentSnapshot matchingLegacy = snapshot(legacyData);
        when(queryResult.getDocuments()).thenReturn(List.of(
                staleFailure, retainedAbnormal, otherReport, otherSource, otherUser, matchingLegacy));

        FirestoreHealthAlertWriteRepository repository = new FirestoreHealthAlertWriteRepository(firestore);
        repository.deleteByUidAndSourceExceptReasonCodes(
                "uid-1", "MEDICAL_REPORT", "rep-1", Set.of("ABNORMAL_BIOMARKER"));

        verify(staleFailure.getReference()).delete();
        verify(matchingLegacy.getReference()).delete();
        verify(retainedAbnormal.getReference(), never()).delete();
        verify(otherReport.getReference(), never()).delete();
        verify(otherSource.getReference(), never()).delete();
        verify(otherUser.getReference(), never()).delete();
        verify(collection).whereEqualTo("uid", "uid-1");
        verify(uidQuery).whereEqualTo("sourceType", "MEDICAL_REPORT");
        verify(sourceTypeQuery).whereEqualTo("sourceId", "rep-1");
        verify(uidQuery, never()).get();
    }

    private static Map<String, Object> storedAlert(String uid, String reasonCode, String status) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("uid", uid);
        data.put("alertId", "doc-alert-1");
        data.put("reasonCode", reasonCode);
        data.put("title", "Title");
        data.put("message", "Message");
        data.put("severity", "MEDIUM");
        data.put("sourceType", "MEDICAL_REPORT");
        data.put("sourceId", "rep-1");
        data.put("status", status);
        data.put("createdAt", Timestamp.ofTimeSecondsAndNanos(NOW.getEpochSecond() - 60, 0));
        data.put("readAt", null);
        data.put("dismissedAt", null);
        data.put("updatedAt", Timestamp.ofTimeSecondsAndNanos(NOW.getEpochSecond() - 60, 0));
        return data;
    }

    private static HealthAlertDocument withStatus(
            HealthAlertDocument alert, String status, Instant readAt, Instant dismissedAt, Instant updatedAt) {
        return new HealthAlertDocument(alert.firestoreDocumentId(), alert.uid(), alert.alertId(), alert.reasonCode(),
                alert.title(), alert.message(), alert.severity(), alert.sourceType(), alert.sourceId(), status,
                alert.createdAt(), readAt, dismissedAt, updatedAt);
    }

    /** One healthAlerts document read through a mocked transaction that runs the callback once. */
    private static final class TransactionFixture {
        final Firestore firestore = mock(Firestore.class);
        final DocumentReference document = mock(DocumentReference.class);
        final Transaction transaction = mock(Transaction.class);
        final FirestoreHealthAlertWriteRepository repository = new FirestoreHealthAlertWriteRepository(firestore);

        @SuppressWarnings("unchecked")
        TransactionFixture(Map<String, Object> stored) {
            CollectionReference collection = mock(CollectionReference.class);
            DocumentSnapshot snapshot = mock(DocumentSnapshot.class);
            when(firestore.collection("healthAlerts")).thenReturn(collection);
            when(collection.document("doc-alert-1")).thenReturn(document);
            when(transaction.get(document)).thenReturn(ApiFutures.immediateFuture(snapshot));
            when(snapshot.getId()).thenReturn("doc-alert-1");
            when(snapshot.exists()).thenReturn(stored != null);
            when(snapshot.getData()).thenAnswer(call -> stored == null ? null : new LinkedHashMap<>(stored));
            when(snapshot.get(org.mockito.ArgumentMatchers.anyString()))
                    .thenAnswer(call -> stored == null ? null : stored.get((String) call.getArgument(0)));
            when(firestore.runTransaction(any())).thenAnswer(invocation -> {
                Transaction.Function<Object> function = invocation.getArgument(0);
                return ApiFutures.immediateFuture(function.updateCallback(transaction));
            });
        }
    }

    private Timestamp timestamp(Instant instant) {
        return Timestamp.ofTimeSecondsAndNanos(instant.getEpochSecond(), instant.getNano());
    }

    private HealthAlertDocument alert() {
        return new HealthAlertDocument(
                "alert-deterministic",
                "uid-1",
                "alert-deterministic",
                "REPORT_PROCESSING_FAILED",
                "Report processing failed",
                "We couldn't process this medical report. You can try again.",
                "MEDIUM",
                "MEDICAL_REPORT",
                "rep-1",
                "UNREAD",
                NOW,
                null,
                null,
                NOW);
    }

    private QueryDocumentSnapshot snapshot(Map<String, Object> data) {
        QueryDocumentSnapshot snapshot = mock(QueryDocumentSnapshot.class);
        DocumentReference reference = mock(DocumentReference.class);
        when(snapshot.getData()).thenReturn(data);
        when(snapshot.getReference()).thenReturn(reference);
        when(reference.delete()).thenReturn(ApiFutures.immediateFuture(mock(WriteResult.class)));
        return snapshot;
    }
}
