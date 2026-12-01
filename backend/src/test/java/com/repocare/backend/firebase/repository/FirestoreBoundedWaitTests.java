package com.repocare.backend.firebase.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.google.api.core.SettableApiFuture;
import com.google.cloud.firestore.CollectionReference;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.Firestore;
import com.repocare.backend.firebase.FirestoreTimeoutException;
import com.repocare.backend.glucose.GlucoseFixtures;
import com.repocare.backend.glucose.ingest.GlucoseBuckets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

/** A stalled Firestore call fails after its deadline instead of blocking (MOCKED Firestore client). */
class FirestoreBoundedWaitTests {

    @Test
    void aFutureThatNeverCompletesTimesOutAndIsCancelled() {
        SettableApiFuture<String> stalled = SettableApiFuture.create();
        long started = System.nanoTime();

        assertThatThrownBy(() -> FirestoreValues.await(stalled, Duration.ofMillis(200), "Stalled call."))
                .isInstanceOf(FirestoreTimeoutException.class);

        assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(5));
        assertThat(stalled.isCancelled()).isTrue();
    }

    @Test
    void aStalledGlucoseTransactionAndReadFailWithinTheirDeadline() {
        Firestore firestore = mock(Firestore.class);
        CollectionReference collection = mock(CollectionReference.class);
        when(firestore.collection(any())).thenReturn(collection);
        when(collection.document(any())).thenReturn(mock(DocumentReference.class));
        when(firestore.runTransaction(any())).thenReturn(SettableApiFuture.create());
        when(firestore.getAll(any(DocumentReference[].class))).thenReturn(SettableApiFuture.create());
        FirestoreGlucoseRecordRepository repository = new FirestoreGlucoseRecordRepository(firestore,
                Duration.ofMillis(200));
        Instant bucket = GlucoseBuckets.start(GlucoseFixtures.NOW);

        assertThatThrownBy(() -> repository.mergeReadings("user-a", GlucoseFixtures.NIGHTSCOUT, bucket, List.of(),
                GlucoseFixtures.NOW, null)).isInstanceOf(FirestoreTimeoutException.class);
        assertThatThrownBy(() -> repository.findReadings("user-a", GlucoseFixtures.NIGHTSCOUT, bucket,
                bucket.plusSeconds(60))).isInstanceOf(FirestoreTimeoutException.class);
    }
}
