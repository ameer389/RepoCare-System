package com.repocare.backend.firebase.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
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
import com.google.cloud.firestore.Transaction;
import com.repocare.backend.firebase.document.DataProvenance;
import com.repocare.backend.firebase.document.HealthSampleBucketDocument;
import com.repocare.backend.firebase.document.HealthSampleBucketDocument.LatestTrend;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class FirestoreHealthSampleMergeTests {

    private static final Instant DAY = Instant.parse("2026-11-21T00:00:00Z");
    private static final String ID = "uid-1_MEDTRONIC_blood-glucose_2026112100";

    private final Firestore firestore = mock(Firestore.class);
    private final CollectionReference collection = mock(CollectionReference.class);
    private final Transaction transaction = mock(Transaction.class);
    private final Map<String, DocumentReference> references = new HashMap<>();
    private final Map<String, DocumentSnapshot> snapshots = new HashMap<>();

    @BeforeEach
    void setUp() {
        when(firestore.collection("healthSamples")).thenReturn(collection);
        when(collection.document(any())).thenAnswer(invocation -> reference(invocation.getArgument(0)));
        when(firestore.runTransaction(any())).thenAnswer(invocation -> {
            Transaction.Function<?> function = invocation.getArgument(0);
            return ApiFutures.immediateFuture(function.updateCallback(transaction));
        });
    }

    private DocumentReference reference(String id) {
        return references.computeIfAbsent(id, key -> {
            DocumentReference reference = mock(DocumentReference.class);
            when(reference.getId()).thenReturn(key);
            DocumentSnapshot snapshot = snapshots.computeIfAbsent(key, k -> {
                DocumentSnapshot missing = mock(DocumentSnapshot.class);
                when(missing.exists()).thenReturn(false);
                return missing;
            });
            when(transaction.get(reference)).thenReturn(ApiFutures.immediateFuture(snapshot));
            return reference;
        });
    }

    private void stored(String id, HealthSampleBucketDocument bucket) {
        DocumentSnapshot snapshot = mock(DocumentSnapshot.class);
        when(snapshot.exists()).thenReturn(true);
        when(snapshot.getId()).thenReturn(id);
        when(snapshot.getData()).thenReturn(FirestoreHealthSampleRepository.toData(bucket));
        snapshots.put(id, snapshot);
    }

    private static HealthSampleMerge merge(List<HealthSampleMerge.Point> points, LatestTrend trend) {
        return new HealthSampleMerge(ID, "uid-1", "MEDTRONIC", "blood-glucose", "mg/dL", "WEARABLE", DAY,
                DAY.plus(Duration.ofDays(1)), "P1D", points, false,
                new DataProvenance("MEDTRONIC_CARELINK", "NGP_BLE", "CGM"), trend, DAY);
    }

    private static HealthSampleMerge.Point at(long offsetSeconds, double value) {
        return new HealthSampleMerge.Point(DAY.plusSeconds(offsetSeconds), value);
    }

    @Test
    @SuppressWarnings("unchecked")
    void aNewBucketIsWrittenInsideTheTransactionWithItsTrend() {
        LatestTrend trend = new LatestTrend(DAY.plusSeconds(600), "Flat");

        HealthSampleMerge.Result result = new FirestoreHealthSampleRepository(firestore)
                .mergeSamples(merge(List.of(at(300, 120), at(600, 125)), trend));

        assertThat(result).isEqualTo(new HealthSampleMerge.Result(2, 0, 0, 2));
        ArgumentCaptor<Map<String, Object>> data = ArgumentCaptor.forClass(Map.class);
        verify(transaction).set(eq(references.get(ID)), data.capture());
        assertThat(data.getValue()).containsEntry("uid", "uid-1").containsEntry("source", "MEDTRONIC")
                .containsEntry("dataType", "blood-glucose").containsEntry("unit", "mg/dL")
                .containsEntry("t", List.of(300L, 600L)).containsEntry("v", List.of(120.0, 125.0))
                .containsEntry("pointCount", 2L).doesNotContainKey("d").doesNotContainKey("o");
        Map<String, Object> storedTrend = (Map<String, Object>) data.getValue().get("latestTrend");
        assertThat(storedTrend).containsEntry("direction", "Flat")
                .containsEntry("recordedAt", Timestamp.ofTimeSecondsAndNanos(DAY.plusSeconds(600).getEpochSecond(), 0));
        // Part 1 did not exist, so no further part is probed; reads are by document id (no query), and no delete.
        verify(transaction).get(references.get(ID));
        assertThat(references).doesNotContainKey(ID + "_p2");
        verify(transaction, never()).delete(any(DocumentReference.class));
    }

    @Test
    void anExistingBucketIsMergedAndTheStoredTrendReadBack() {
        HealthSampleMerger.Plan first = HealthSampleMerger.plan(
                merge(List.of(at(300, 120)), new LatestTrend(DAY.plusSeconds(300), "SingleUp")), List.of());
        stored(ID, first.writes().get(0));

        HealthSampleMerge.Result result = new FirestoreHealthSampleRepository(firestore)
                .mergeSamples(merge(List.of(at(60, 100)), null));

        assertThat(result).isEqualTo(new HealthSampleMerge.Result(1, 0, 0, 2));
        ArgumentCaptor<Map<String, Object>> data = ArgumentCaptor.forClass(Map.class);
        verify(transaction).set(eq(references.get(ID)), data.capture());
        assertThat(data.getValue()).containsEntry("t", List.of(60L, 300L));
        assertThat(data.getValue()).containsKey("latestTrend");   // newest point unchanged: its trend survives
    }

    @Test
    void anIdempotentReMergeWritesNothing() {
        HealthSampleMerger.Plan first = HealthSampleMerger.plan(merge(List.of(at(300, 120)), null), List.of());
        stored(ID, first.writes().get(0));

        HealthSampleMerge.Result result = new FirestoreHealthSampleRepository(firestore)
                .mergeSamples(merge(List.of(at(300, 120)), null));

        assertThat(result.changed()).isFalse();
        verify(transaction, never()).set(any(DocumentReference.class), any(Map.class));
        verify(transaction, never()).delete(any(DocumentReference.class));
    }

    @Test
    void googleHealthBucketsAreWrittenWithoutATrendField() {
        HealthSampleBucketDocument googleHealth = new HealthSampleBucketDocument("uid-1_GOOGLE_HEALTH_steps_2026112100",
                "uid-1", "GOOGLE_HEALTH", "steps", "count", "WEARABLE", DAY, DAY.plus(Duration.ofDays(1)), "P1D",
                null, 1, List.of(0L), List.of(10.0), null, null, 1, 10.0, 10.0, 10.0, 10.0, List.of(), DAY, 1);

        Map<String, Object> data = FirestoreHealthSampleRepository.toData(googleHealth);

        assertThat(data).doesNotContainKey("latestTrend");
        assertThat(googleHealth.latestTrend()).isNull();
    }
}
