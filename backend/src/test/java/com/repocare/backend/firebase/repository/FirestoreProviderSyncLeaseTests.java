package com.repocare.backend.firebase.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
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
import com.google.cloud.firestore.FieldValue;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.Query;
import com.google.cloud.firestore.QueryDocumentSnapshot;
import com.google.cloud.firestore.QuerySnapshot;
import com.google.cloud.firestore.SetOptions;
import com.google.cloud.firestore.Transaction;
import com.repocare.backend.firebase.document.ProviderConnectionDocument.MetricSyncState;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** The fenced Medtronic sync lease against (mocked) Firestore transactions. */
class FirestoreProviderSyncLeaseTests {

    private static final Instant NOW = Instant.parse("2026-11-21T10:00:00Z");
    private static final Map<String, Object> SESSION = Map.of("keyId", "m1", "iv", "iv", "ciphertext", "ct");

    private final Firestore firestore = mock(Firestore.class);
    private final CollectionReference collection = mock(CollectionReference.class);
    private final DocumentReference document = mock(DocumentReference.class);
    private final DocumentSnapshot snapshot = mock(DocumentSnapshot.class);
    private final Transaction transaction = mock(Transaction.class);
    private FirestoreProviderConnectionRepository repository;

    @BeforeEach
    void setUp() {
        when(firestore.collection("providerConnections")).thenReturn(collection);
        when(collection.document("uid-1_MEDTRONIC")).thenReturn(document);
        when(transaction.get(document)).thenReturn(ApiFutures.immediateFuture(snapshot));
        when(firestore.runTransaction(any())).thenAnswer(invocation -> {
            Transaction.Function<?> function = invocation.getArgument(0);
            return ApiFutures.immediateFuture(function.updateCallback(transaction));
        });
        when(document.set(any(Map.class), any(SetOptions.class))).thenReturn(ApiFutures.immediateFuture(null));
        repository = new FirestoreProviderConnectionRepository(firestore);
    }

    private static Timestamp ts(Instant instant) {
        return Timestamp.ofTimeSecondsAndNanos(instant.getEpochSecond(), instant.getNano());
    }

    private void connected(Map<String, Object> lease, Instant lastAttempt, Long sequence) {
        when(snapshot.exists()).thenReturn(true);
        when(snapshot.getString("uid")).thenReturn("uid-1");
        when(snapshot.getString("status")).thenReturn("CONNECTED");
        when(snapshot.get("encryptedSession")).thenReturn(SESSION);
        when(snapshot.get("syncLease")).thenReturn(lease);
        when(snapshot.get("lastSyncAttemptAt")).thenReturn(lastAttempt == null ? null : ts(lastAttempt));
        when(snapshot.get("syncLeaseSequence")).thenReturn(sequence);
    }

    private ProviderSyncLease.Attempt acquire(Instant now) {
        return repository.acquireSyncLease("uid-1", "MEDTRONIC", "worker-b", now, now.plus(Duration.ofMinutes(3)),
                Duration.ofSeconds(60));
    }

    // ---- acquire ------------------------------------------------------------------------------------------------

    @Test
    @SuppressWarnings("unchecked")
    void acquireIssuesTheNextTokenAndRecordsTheAttemptInOneTransaction() {
        connected(null, NOW.minusSeconds(600), 7L);

        ProviderSyncLease.Attempt attempt = acquire(NOW);

        assertThat(attempt.acquired()).isTrue();
        assertThat(attempt.token()).isEqualTo(8);
        ArgumentCaptor<Map<String, Object>> data = ArgumentCaptor.forClass(Map.class);
        verify(transaction).set(eq(document), data.capture(), any(SetOptions.class));
        assertThat(data.getValue()).containsEntry("syncLeaseSequence", 8L)
                .containsEntry("lastSyncAttemptAt", ts(NOW));
        assertThat((Map<String, Object>) data.getValue().get("syncLease")).containsEntry("owner", "worker-b")
                .containsEntry("token", 8L).containsEntry("expiresAt", ts(NOW.plus(Duration.ofMinutes(3))));
        verify(document, never()).set(any(Map.class), any(SetOptions.class));   // never a blind write
    }

    @Test
    void anUnexpiredLeaseOfAnyOwnerIsHeld() {
        connected(Map.of("owner", "worker-a", "expiresAt", ts(NOW.plusSeconds(30)), "token", 7L),
                NOW.minusSeconds(150), 7L);

        assertThat(acquire(NOW).status()).isEqualTo(ProviderSyncLease.Status.HELD);
        verify(transaction, never()).set(any(DocumentReference.class), any(Map.class), any(SetOptions.class));
    }

    @Test
    void anExpiredLeaseOfACrashedWorkerCanBeTakenOverWithAHigherToken() {
        connected(Map.of("owner", "worker-a", "expiresAt", ts(NOW.minusSeconds(1)), "token", 7L),
                NOW.minusSeconds(200), 7L);

        ProviderSyncLease.Attempt attempt = acquire(NOW);

        assertThat(attempt.acquired()).isTrue();
        assertThat(attempt.token()).isEqualTo(8);
    }

    @Test
    void aRecentAttemptIsThrottledWithTheRemainingTime() {
        connected(null, NOW.minusSeconds(20), 3L);

        ProviderSyncLease.Attempt attempt = acquire(NOW);

        assertThat(attempt.status()).isEqualTo(ProviderSyncLease.Status.THROTTLED);
        assertThat(attempt.retryAfter()).isEqualTo(Duration.ofSeconds(40));
        verify(transaction, never()).set(any(DocumentReference.class), any(Map.class), any(SetOptions.class));
    }

    @Test
    void notConnectedSessionlessOrForeignDocumentsAreNotEligible() {
        connected(null, null, null);
        when(snapshot.getString("status")).thenReturn("NEEDS_REAUTH");
        assertThat(acquire(NOW).status()).isEqualTo(ProviderSyncLease.Status.NOT_ELIGIBLE);

        connected(null, null, null);
        when(snapshot.get("encryptedSession")).thenReturn(null);
        assertThat(acquire(NOW).status()).isEqualTo(ProviderSyncLease.Status.NOT_ELIGIBLE);

        connected(null, null, null);
        when(snapshot.getString("uid")).thenReturn("uid-2");
        assertThat(acquire(NOW).status()).isEqualTo(ProviderSyncLease.Status.NOT_ELIGIBLE);

        when(snapshot.exists()).thenReturn(false);
        assertThat(acquire(NOW).status()).isEqualTo(ProviderSyncLease.Status.NOT_ELIGIBLE);
        verify(transaction, never()).set(any(DocumentReference.class), any(Map.class), any(SetOptions.class));
    }

    // ---- renew / complete / release: fenced by owner AND token -------------------------------------------------

    @Test
    void renewRequiresTheSameOwnerTheSameTokenAndAnUnexpiredLease() {
        connected(Map.of("owner", "worker-b", "expiresAt", ts(NOW.plusSeconds(60)), "token", 8L), NOW, 8L);
        assertThat(repository.renewSyncLease("uid-1", "MEDTRONIC", "worker-b", 8, NOW, NOW.plusSeconds(180))).isTrue();

        assertThat(repository.renewSyncLease("uid-1", "MEDTRONIC", "worker-b", 7, NOW, NOW.plusSeconds(180)))
                .as("old token").isFalse();
        assertThat(repository.renewSyncLease("uid-1", "MEDTRONIC", "worker-a", 8, NOW, NOW.plusSeconds(180)))
                .as("other owner").isFalse();
        assertThat(repository.renewSyncLease("uid-1", "MEDTRONIC", "worker-b", 8, NOW.plusSeconds(61),
                NOW.plusSeconds(240))).as("expired").isFalse();
    }

    @Test
    @SuppressWarnings("unchecked")
    void completeRecordsTheOutcomeAndReleasesTheLeaseAtomically() {
        connected(Map.of("owner", "worker-b", "expiresAt", ts(NOW.plusSeconds(60)), "token", 8L), NOW, 8L);
        MetricSyncState metric = new MetricSyncState("HAS_DATA", "medtronic-carelink", NOW, NOW, NOW, null, 12L, null);

        boolean recorded = repository.completeSync("uid-1", "MEDTRONIC", "worker-b", 8,
                new ProviderSyncLease.Completion("blood-glucose", metric, NOW, "SUCCESS", NOW.plusSeconds(300), 0, NOW));

        assertThat(recorded).isTrue();
        ArgumentCaptor<Map<String, Object>> data = ArgumentCaptor.forClass(Map.class);
        verify(transaction).set(eq(document), data.capture(), any(SetOptions.class));
        assertThat(data.getValue()).containsEntry("syncLease", FieldValue.delete())
                .containsEntry("nextSyncAt", ts(NOW.plusSeconds(300))).containsEntry("syncFailureCount", 0L)
                .containsEntry("lastSyncResult", "SUCCESS").containsKey("metrics")
                .doesNotContainKeys("encryptedSession", "status", "statusReason");
    }

    @Test
    void aStaleWorkersCompletionWritesNothing() {
        // Lease re-issued to another worker (token 9), or removed by a disconnect (no lease at all).
        connected(Map.of("owner", "worker-c", "expiresAt", ts(NOW.plusSeconds(60)), "token", 9L), NOW, 9L);
        ProviderSyncLease.Completion completion = new ProviderSyncLease.Completion("blood-glucose", null, null,
                "FAILED_X", NOW.plusSeconds(300), 1, NOW);
        assertThat(repository.completeSync("uid-1", "MEDTRONIC", "worker-b", 8, completion)).isFalse();

        connected(null, NOW, 9L);
        assertThat(repository.completeSync("uid-1", "MEDTRONIC", "worker-b", 8, completion)).isFalse();
        repository.releaseSyncLease("uid-1", "MEDTRONIC", "worker-b", 8);

        verify(transaction, never()).set(any(DocumentReference.class), any(Map.class), any(SetOptions.class));
    }

    // ---- due query ----------------------------------------------------------------------------------------------

    @Test
    void theDueQueryIsScopedBoundedOrderedAndProjected() {
        Query query = mock(Query.class);
        QuerySnapshot result = mock(QuerySnapshot.class);
        QueryDocumentSnapshot row = mock(QueryDocumentSnapshot.class);
        when(collection.whereEqualTo("provider", "MEDTRONIC")).thenReturn(query);
        when(query.whereEqualTo("status", "CONNECTED")).thenReturn(query);
        when(query.whereLessThanOrEqualTo(eq("nextSyncAt"), any())).thenReturn(query);
        when(query.orderBy("nextSyncAt")).thenReturn(query);
        when(query.limit(anyInt())).thenReturn(query);
        when(query.select(anyString())).thenReturn(query);
        when(query.get()).thenReturn(ApiFutures.immediateFuture(result));
        when(result.getDocuments()).thenReturn(List.of(row));
        when(row.getString("uid")).thenReturn("uid-1");

        assertThat(repository.findDueSyncs("MEDTRONIC", NOW, 25)).containsExactly("uid-1");

        verify(query).whereLessThanOrEqualTo("nextSyncAt", ts(NOW));
        verify(query).limit(25);
        verify(query).select("uid");   // only the uid is transferred, never a session
    }
}
