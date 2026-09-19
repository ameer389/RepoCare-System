package com.repocare.backend.firebase.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.google.api.core.ApiFutures;
import com.google.cloud.Timestamp;
import com.google.cloud.firestore.CollectionReference;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.WriteResult;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class FirestoreHealthAlertWriteRepositoryTests {

    private static final Instant NOW = Instant.parse("2026-09-20T12:00:00Z");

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

    private Timestamp timestamp(Instant instant) {
        return Timestamp.ofTimeSecondsAndNanos(instant.getEpochSecond(), instant.getNano());
    }
}
