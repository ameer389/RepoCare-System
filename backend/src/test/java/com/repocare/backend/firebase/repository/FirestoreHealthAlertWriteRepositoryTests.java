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
    void markReadUpdatesOnlyStatusReadAtAndUpdatedAt() {
        Firestore firestore = mock(Firestore.class);
        CollectionReference collection = mock(CollectionReference.class);
        DocumentReference document = mock(DocumentReference.class);
        when(firestore.collection("healthAlerts")).thenReturn(collection);
        when(collection.document("doc-alert-1")).thenReturn(document);
        when(document.update(any(Map.class))).thenReturn(ApiFutures.immediateFuture(mock(WriteResult.class)));
        FirestoreHealthAlertWriteRepository repository = new FirestoreHealthAlertWriteRepository(firestore);

        repository.markRead("doc-alert-1", NOW, NOW);

        ArgumentCaptor<Map<String, Object>> updates = ArgumentCaptor.forClass(Map.class);
        verify(document).update(updates.capture());
        assertThat(updates.getValue()).containsExactlyInAnyOrderEntriesOf(Map.of(
                "status", "READ",
                "readAt", timestamp(NOW),
                "updatedAt", timestamp(NOW)));
        assertThat(updates.getValue()).doesNotContainKeys("dismissedAt", "reasonCode", "title", "message");
    }

    @Test
    @SuppressWarnings("unchecked")
    void dismissUpdatesOnlyStatusDismissedAtAndUpdatedAt() {
        Firestore firestore = mock(Firestore.class);
        CollectionReference collection = mock(CollectionReference.class);
        DocumentReference document = mock(DocumentReference.class);
        when(firestore.collection("healthAlerts")).thenReturn(collection);
        when(collection.document("doc-alert-1")).thenReturn(document);
        when(document.update(any(Map.class))).thenReturn(ApiFutures.immediateFuture(mock(WriteResult.class)));
        FirestoreHealthAlertWriteRepository repository = new FirestoreHealthAlertWriteRepository(firestore);

        repository.dismiss("doc-alert-1", NOW, NOW);

        ArgumentCaptor<Map<String, Object>> updates = ArgumentCaptor.forClass(Map.class);
        verify(document).update(updates.capture());
        assertThat(updates.getValue()).containsExactlyInAnyOrderEntriesOf(Map.of(
                "status", "DISMISSED",
                "dismissedAt", timestamp(NOW),
                "updatedAt", timestamp(NOW)));
        assertThat(updates.getValue()).doesNotContainKeys("readAt", "reasonCode", "title", "message");
    }

    @Test
    void cleanupQueriesByUidThenDeletesOnlyMatchingSourceReportAndUnretainedReasons() {
        Firestore firestore = mock(Firestore.class);
        CollectionReference collection = mock(CollectionReference.class);
        Query uidQuery = mock(Query.class);
        QuerySnapshot queryResult = mock(QuerySnapshot.class);
        when(firestore.collection("healthAlerts")).thenReturn(collection);
        when(collection.whereEqualTo("uid", "uid-1")).thenReturn(uidQuery);
        when(uidQuery.get()).thenReturn(ApiFutures.immediateFuture(queryResult));

        QueryDocumentSnapshot staleFailure = snapshot(
                Map.of("sourceType", "MEDICAL_REPORT", "sourceId", "rep-1", "reasonCode", "REPORT_PROCESSING_FAILED"));
        QueryDocumentSnapshot retainedAbnormal = snapshot(
                Map.of("sourceType", "MEDICAL_REPORT", "sourceId", "rep-1", "reasonCode", "ABNORMAL_BIOMARKER"));
        QueryDocumentSnapshot otherReport = snapshot(
                Map.of("sourceType", "MEDICAL_REPORT", "sourceId", "rep-2", "reasonCode", "REPORT_PROCESSING_FAILED"));
        QueryDocumentSnapshot otherSource = snapshot(
                Map.of("sourceType", "DEVICE", "sourceId", "rep-1", "reasonCode", "DEVICE_DISCONNECTED"));
        Map<String, Object> legacyData = new LinkedHashMap<>();
        legacyData.put("sourceType", "MEDICAL_REPORT");
        legacyData.put("sourceId", "rep-1");
        legacyData.put("reasonCode", null);
        QueryDocumentSnapshot matchingLegacy = snapshot(legacyData);
        when(queryResult.getDocuments()).thenReturn(List.of(
                staleFailure, retainedAbnormal, otherReport, otherSource, matchingLegacy));

        FirestoreHealthAlertWriteRepository repository = new FirestoreHealthAlertWriteRepository(firestore);
        repository.deleteByUidAndSourceExceptReasonCodes(
                "uid-1", "MEDICAL_REPORT", "rep-1", Set.of("ABNORMAL_BIOMARKER"));

        verify(staleFailure.getReference()).delete();
        verify(matchingLegacy.getReference()).delete();
        verify(retainedAbnormal.getReference(), never()).delete();
        verify(otherReport.getReference(), never()).delete();
        verify(otherSource.getReference(), never()).delete();
        verify(collection).whereEqualTo("uid", "uid-1");
        verify(uidQuery, never()).whereEqualTo(org.mockito.ArgumentMatchers.anyString(), any());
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
