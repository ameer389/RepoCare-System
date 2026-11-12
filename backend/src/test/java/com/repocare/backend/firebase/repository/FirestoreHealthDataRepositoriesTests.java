package com.repocare.backend.firebase.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.google.api.core.ApiFutures;
import com.google.cloud.firestore.CollectionReference;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.Query;
import com.google.cloud.firestore.QueryDocumentSnapshot;
import com.google.cloud.firestore.QuerySnapshot;
import com.google.cloud.firestore.WriteBatch;
import com.repocare.backend.firebase.document.DataProvenance;
import com.repocare.backend.firebase.document.HealthSampleBucketDocument;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class FirestoreHealthDataRepositoriesTests {

    private static final Instant START = Instant.parse("2026-11-12T08:00:00Z");

    @Test
    void bucketsAreStoredAsPlainParallelArraysWithoutPerPointOriginsWhenUniform() {
        Map<String, Object> data = FirestoreHealthSampleRepository.toData(bucket("b1", "uid-1", null));

        assertThat(data).containsEntry("uid", "uid-1")
                .containsEntry("source", "GOOGLE_HEALTH")
                .containsEntry("dataType", "heart-rate")
                .containsEntry("t", List.of(0L, 60L))
                .containsEntry("v", List.of(70.0, 72.0))
                .containsEntry("pointCount", 2L)
                .doesNotContainKey("o")
                .doesNotContainKey("d");
        assertThat(data.toString()).doesNotContain("token");
    }

    @Test
    void replacingBucketsWritesNewOnesAndDeletesStaleBucketsInTheWindow() {
        Firestore firestore = mock(Firestore.class);
        CollectionReference collection = mock(CollectionReference.class, RETURNS_DEEP_STUBS);
        WriteBatch batch = mock(WriteBatch.class);
        when(firestore.collection("healthSamples")).thenReturn(collection);
        when(firestore.batch()).thenReturn(batch);
        when(batch.commit()).thenReturn(ApiFutures.immediateFuture(List.of()));
        DocumentReference kept = mock(DocumentReference.class);
        when(collection.document("b1")).thenReturn(kept);

        QueryDocumentSnapshot staleSnapshot = mock(QueryDocumentSnapshot.class);
        DocumentReference stale = mock(DocumentReference.class);
        when(staleSnapshot.getId()).thenReturn("b-old");
        when(staleSnapshot.getReference()).thenReturn(stale);
        QueryDocumentSnapshot keptSnapshot = mock(QueryDocumentSnapshot.class);
        when(keptSnapshot.getId()).thenReturn("b1");
        QuerySnapshot existing = mock(QuerySnapshot.class);
        when(existing.getDocuments()).thenReturn(List.of(staleSnapshot, keptSnapshot));
        Query query = collection.whereEqualTo("uid", "uid-1").whereEqualTo("source", "GOOGLE_HEALTH")
                .whereEqualTo("dataType", "heart-rate").whereGreaterThanOrEqualTo(any(String.class), any())
                .whereLessThan(any(String.class), any()).select("part");
        when(query.get()).thenReturn(ApiFutures.immediateFuture(existing));

        new FirestoreHealthSampleRepository(firestore).replaceBuckets("uid-1", "GOOGLE_HEALTH", "heart-rate", START,
                START.plusSeconds(86400), List.of(bucket("b1", "uid-1", null)));

        verify(batch).set(org.mockito.ArgumentMatchers.eq(kept), anyMap());
        verify(batch).delete(stale);
        verify(batch, never()).delete(kept);
    }

    @Test
    void bucketsForAnotherUserAreRejected() {
        Firestore firestore = mock(Firestore.class);

        assertThatThrownBy(() -> new FirestoreHealthSampleRepository(firestore).replaceBuckets("uid-1",
                "GOOGLE_HEALTH", "heart-rate", START, START.plusSeconds(3600), List.of(bucket("b1", "uid-2", null))))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static HealthSampleBucketDocument bucket(String id, String uid, List<String> origins) {
        return new HealthSampleBucketDocument(id, uid, "GOOGLE_HEALTH", "heart-rate", "bpm", "WEARABLE", START,
                START.plusSeconds(3600), "PT1H", "+03:00", 1, List.of(0L, 60L), List.of(70.0, 72.0), null, origins, 2,
                70.0, 72.0, 71.0, null, List.of(new DataProvenance("FITBIT", "Charge 6", "PASSIVELY_MEASURED")),
                START, 1);
    }
}
