package com.repocare.backend.firebase.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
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
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

/**
 * The guarded glucose merge against (mocked) Firestore: the lease is read through the SAME transaction that writes
 * the bucket, a concurrent change is caught on retry, and a rejection never writes.
 */
class FirestoreGuardedMergeTests {

    private static final Instant NOW = Instant.parse("2026-11-21T10:00:00Z");
    private static final Instant DAY = Instant.parse("2026-11-21T00:00:00Z");
    private static final String BUCKET = "uid-1_MEDTRONIC_blood-glucose_2026112100";
    private static final ProviderSyncLease.Guard GUARD = new ProviderSyncLease.Guard("MEDTRONIC", "worker-a", 8, NOW);

    private final Firestore firestore = mock(Firestore.class);
    private final CollectionReference connections = mock(CollectionReference.class);
    private final CollectionReference samples = mock(CollectionReference.class);
    private final DocumentReference connection = mock(DocumentReference.class);
    private final Map<String, DocumentReference> buckets = new HashMap<>();
    private FirestoreHealthSampleRepository repository;

    @BeforeEach
    void setUp() {
        when(firestore.collection("providerConnections")).thenReturn(connections);
        when(firestore.collection("healthSamples")).thenReturn(samples);
        when(connections.document("uid-1_MEDTRONIC")).thenReturn(connection);
        when(samples.document(any())).thenAnswer(invocation -> buckets.computeIfAbsent(invocation.getArgument(0),
                id -> mock(DocumentReference.class)));
        repository = new FirestoreHealthSampleRepository(firestore);
    }

    private static Timestamp ts(Instant instant) {
        return Timestamp.ofTimeSecondsAndNanos(instant.getEpochSecond(), instant.getNano());
    }

    private static HealthSampleMerge merge() {
        return new HealthSampleMerge(BUCKET, "uid-1", "MEDTRONIC", "blood-glucose", "mg/dL", "WEARABLE", DAY,
                DAY.plus(Duration.ofDays(1)), "P1D", List.of(new HealthSampleMerge.Point(DAY.plusSeconds(36_000), 120)),
                false, new DataProvenance("MEDTRONIC_CARELINK", "NGP", "CGM"), null, NOW);
    }

    /** A connection snapshot; {@code lease} null means no lease field. */
    private static DocumentSnapshot connectionState(String status, boolean session, String owner, Long token,
            Instant expiresAt) {
        DocumentSnapshot snapshot = mock(DocumentSnapshot.class);
        when(snapshot.exists()).thenReturn(true);
        when(snapshot.getString("uid")).thenReturn("uid-1");
        when(snapshot.getString("status")).thenReturn(status);
        when(snapshot.get("encryptedSession")).thenReturn(session
                ? Map.of("keyId", "m1", "iv", "iv", "ciphertext", "ct") : null);
        when(snapshot.get("syncLease")).thenReturn(owner == null ? null
                : Map.of("owner", owner, "token", token, "expiresAt", ts(expiresAt)));
        return snapshot;
    }

    private static DocumentSnapshot validLease() {
        return connectionState("CONNECTED", true, "worker-a", 8L, NOW.plusSeconds(120));
    }

    /** A transaction attempt that reads {@code connectionSnapshot} for the lease and finds no stored bucket. */
    private Transaction attempt(DocumentSnapshot connectionSnapshot) {
        Transaction transaction = mock(Transaction.class);
        when(transaction.get(connection)).thenReturn(ApiFutures.immediateFuture(connectionSnapshot));
        DocumentSnapshot missing = mock(DocumentSnapshot.class);
        when(missing.exists()).thenReturn(false);
        when(transaction.get(any(DocumentReference.class))).thenAnswer(invocation ->
                invocation.getArgument(0) == connection
                        ? ApiFutures.immediateFuture(connectionSnapshot)
                        : ApiFutures.immediateFuture(missing));
        return transaction;
    }

    /** Runs the function like the real SDK: an exception inside it fails the returned future. */
    private void runEachAttemptLikeTheSdk(Transaction... attempts) {
        AtomicInteger call = new AtomicInteger();
        when(firestore.runTransaction(any())).thenAnswer(invocation -> {
            Transaction.Function<?> function = invocation.getArgument(0);
            Object result = null;
            for (Transaction transaction : attempts) {
                call.incrementAndGet();
                try {
                    result = function.updateCallback(transaction);
                } catch (Exception failure) {
                    return ApiFutures.immediateFailedFuture(failure);
                }
                // Earlier attempts stand for contention: the SDK discards their writes and calls the function again.
            }
            return ApiFutures.immediateFuture(result);
        });
    }

    @Test
    void theLeaseIsReadThroughTheSameTransactionBeforeTheBucketIsWritten() {
        Transaction transaction = attempt(validLease());
        runEachAttemptLikeTheSdk(transaction);

        HealthSampleMerge.Result result = repository.mergeSamplesUnderLease(merge(), GUARD);

        assertThat(result.added()).isEqualTo(1);
        InOrder order = inOrder(transaction);
        order.verify(transaction).get(connection);                                    // lease read, transactional
        order.verify(transaction).set(eq(buckets.get(BUCKET)), any(Map.class));      // then the bucket write
        verify(connection, never()).get();                                           // never a non-transactional read
    }

    @Test
    void everyGuardFailureRejectsWithoutAnyWrite() {
        List<DocumentSnapshot> stale = List.of(
                connectionState("CONNECTED", true, "worker-b", 9L, NOW.plusSeconds(120)),  // taken over (new token)
                connectionState("CONNECTED", true, "worker-a", 7L, NOW.plusSeconds(120)),  // older token
                connectionState("CONNECTED", true, "worker-a", 8L, NOW.minusSeconds(1)),   // expired
                connectionState("CONNECTED", true, null, null, null),                      // released / reconnected
                connectionState("DISCONNECTED", false, null, null, null),                  // disconnected
                connectionState("NEEDS_REAUTH", false, null, null, null),                  // reauth
                connectionState("CONNECTED", false, "worker-a", 8L, NOW.plusSeconds(120))); // no session
        for (DocumentSnapshot state : stale) {
            Transaction transaction = attempt(state);
            runEachAttemptLikeTheSdk(transaction);

            assertThatThrownBy(() -> repository.mergeSamplesUnderLease(merge(), GUARD))
                    .isInstanceOf(ProviderSyncLease.LeaseNotHeldException.class);
            verify(transaction, never()).set(any(DocumentReference.class), any(Map.class));
            verify(transaction, never()).delete(any(DocumentReference.class));
        }
    }

    @Test
    void aConcurrentLeaseChangeForcesARetryWhichRejectsInsteadOfCommittingStaleData() {
        // Attempt 1 saw a valid lease, but the document changed before commit (contention): the SDK retries.
        // Attempt 2 reads the NEW state — the lease was taken over — and must reject.
        Transaction contended = attempt(validLease());
        Transaction retry = attempt(connectionState("CONNECTED", true, "worker-b", 9L, NOW.plusSeconds(180)));
        runEachAttemptLikeTheSdk(contended, retry);

        assertThatThrownBy(() -> repository.mergeSamplesUnderLease(merge(), GUARD))
                .isInstanceOf(ProviderSyncLease.LeaseNotHeldException.class);
        verify(retry).get(connection);
        verify(retry, never()).set(any(DocumentReference.class), any(Map.class));
    }

    @Test
    void aRejectionSurfacesAsALostLeaseNotAsAStorageError() {
        // The real SDK wraps an exception thrown inside the transaction in the failed future; it must be unwrapped.
        runEachAttemptLikeTheSdk(attempt(connectionState("DISCONNECTED", false, null, null, null)));

        assertThatThrownBy(() -> repository.mergeSamplesUnderLease(merge(), GUARD))
                .isExactlyInstanceOf(ProviderSyncLease.LeaseNotHeldException.class);
    }

    @Test
    void aGenuineStorageFailureIsStillReportedAsSuch() {
        when(firestore.runTransaction(any())).thenReturn(ApiFutures.immediateFailedFuture(
                new IllegalStateException("UNAVAILABLE")));

        assertThatThrownBy(() -> repository.mergeSamplesUnderLease(merge(), GUARD))
                .isInstanceOf(com.repocare.backend.firebase.FirestorePersistenceException.class);
    }

    @Test
    void theUnguardedM3MergeIsUnchangedAndReadsNoLease() {
        Transaction transaction = attempt(validLease());
        runEachAttemptLikeTheSdk(transaction);

        repository.mergeSamples(merge());

        verify(transaction, never()).get(connection);
        verify(transaction).set(eq(buckets.get(BUCKET)), any(Map.class));
    }
}
