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
import com.google.cloud.firestore.SetOptions;
import com.google.cloud.firestore.Transaction;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class FirestoreProviderRepositoriesTests {

    private static final Instant NOW = Instant.parse("2026-11-12T10:00:00Z");

    private final Firestore firestore = mock(Firestore.class);
    private final CollectionReference collection = mock(CollectionReference.class);
    private final DocumentReference document = mock(DocumentReference.class);
    private final DocumentSnapshot snapshot = mock(DocumentSnapshot.class);
    private final Transaction transaction = mock(Transaction.class);

    @BeforeEach
    void transactions() {
        when(transaction.get(document)).thenReturn(ApiFutures.immediateFuture(snapshot));
        when(firestore.runTransaction(any())).thenAnswer(invocation -> {
            Transaction.Function<?> function = invocation.getArgument(0);
            return ApiFutures.immediateFuture(function.updateCallback(transaction));
        });
    }

    @Test
    void oauthStateIsDeletedWhenConsumedAndReturnedOnlyIfUnexpired() {
        when(firestore.collection("oauthStates")).thenReturn(collection);
        when(collection.document("hash-1")).thenReturn(document);
        when(snapshot.exists()).thenReturn(true);
        when(snapshot.getData()).thenReturn(Map.of(
                "uid", "uid-1",
                "provider", "GOOGLE_HEALTH",
                "expiresAt", Timestamp.ofTimeSecondsAndNanos(NOW.plusSeconds(60).getEpochSecond(), 0)));
        FirestoreOAuthStateRepository repository = new FirestoreOAuthStateRepository(firestore);

        assertThat(repository.consume("hash-1", NOW)).hasValueSatisfying(state -> assertThat(state.uid()).isEqualTo("uid-1"));
        assertThat(repository.consume("hash-1", NOW.plusSeconds(61))).isEmpty();
        verify(transaction, org.mockito.Mockito.times(2)).delete(document);
    }

    @Test
    void missingOAuthStateIsNotConsumed() {
        when(firestore.collection("oauthStates")).thenReturn(collection);
        when(collection.document("hash-1")).thenReturn(document);
        when(snapshot.exists()).thenReturn(false);

        assertThat(new FirestoreOAuthStateRepository(firestore).consume("hash-1", NOW)).isEmpty();
        verify(transaction, never()).delete(document);
    }

    @Test
    void accountLinkIsCreatedOnceAndRejectedForAnotherUser() {
        when(firestore.collection("providerAccountLinks")).thenReturn(collection);
        when(collection.document("GOOGLE_HEALTH_health-1")).thenReturn(document);
        FirestoreProviderConnectionRepository repository = new FirestoreProviderConnectionRepository(firestore);

        when(snapshot.exists()).thenReturn(false);
        assertThat(repository.claimAccountLink("GOOGLE_HEALTH", "health-1", "uid-1", NOW)).isTrue();
        verify(transaction).set(eq(document), any(Map.class));

        when(snapshot.exists()).thenReturn(true);
        when(snapshot.getString("uid")).thenReturn("uid-1");
        assertThat(repository.claimAccountLink("GOOGLE_HEALTH", "health-1", "uid-1", NOW)).isTrue();
        assertThat(repository.claimAccountLink("GOOGLE_HEALTH", "health-1", "uid-2", NOW)).isFalse();
    }

    @Test
    @SuppressWarnings("unchecked")
    void leaseIsRefusedWhileAnotherOwnerHoldsIt() {
        when(firestore.collection("providerConnections")).thenReturn(collection);
        when(collection.document("uid-1_GOOGLE_HEALTH")).thenReturn(document);
        when(snapshot.exists()).thenReturn(true);
        when(snapshot.get("syncLease")).thenReturn(Map.of(
                "owner", "sync-a",
                "expiresAt", Timestamp.ofTimeSecondsAndNanos(NOW.plusSeconds(60).getEpochSecond(), 0)));
        FirestoreProviderConnectionRepository repository = new FirestoreProviderConnectionRepository(firestore);

        assertThat(repository.acquireLease("uid-1", "GOOGLE_HEALTH", "sync-b", NOW, NOW.plusSeconds(120))).isFalse();
        assertThat(repository.acquireLease("uid-1", "GOOGLE_HEALTH", "sync-b", NOW.plusSeconds(61), NOW.plusSeconds(180)))
                .isTrue();
        ArgumentCaptor<Map<String, Object>> data = ArgumentCaptor.forClass(Map.class);
        verify(transaction).set(eq(document), data.capture(), any(SetOptions.class));
        assertThat((Map<String, Object>) data.getValue().get("syncLease")).containsEntry("owner", "sync-b");
    }

    @Test
    @SuppressWarnings("unchecked")
    void leaseIsRenewedOnlyByItsCurrentOwnerAndNeverRetakenAfterATakeover() {
        when(firestore.collection("providerConnections")).thenReturn(collection);
        when(collection.document("uid-1_GOOGLE_HEALTH")).thenReturn(document);
        when(snapshot.exists()).thenReturn(true);
        when(snapshot.get("syncLease")).thenReturn(Map.of(
                "owner", "delete-1",
                "expiresAt", Timestamp.ofTimeSecondsAndNanos(NOW.plusSeconds(60).getEpochSecond(), 0)));
        FirestoreProviderConnectionRepository repository = new FirestoreProviderConnectionRepository(firestore);

        // GH-3: the deletion holds the lease, so the older sync cannot renew it.
        assertThat(repository.renewLease("uid-1", "GOOGLE_HEALTH", "sync-a", NOW.plusSeconds(120))).isFalse();
        verify(transaction, never()).set(eq(document), any(Map.class), any(SetOptions.class));

        when(snapshot.get("syncLease")).thenReturn(null);
        assertThat(repository.renewLease("uid-1", "GOOGLE_HEALTH", "sync-a", NOW.plusSeconds(120))).isFalse();
        verify(transaction, never()).set(eq(document), any(Map.class), any(SetOptions.class));

        when(snapshot.get("syncLease")).thenReturn(Map.of(
                "owner", "sync-a",
                "expiresAt", Timestamp.ofTimeSecondsAndNanos(NOW.plusSeconds(10).getEpochSecond(), 0)));
        assertThat(repository.renewLease("uid-1", "GOOGLE_HEALTH", "sync-a", NOW.plusSeconds(120))).isTrue();
        ArgumentCaptor<Map<String, Object>> data = ArgumentCaptor.forClass(Map.class);
        verify(transaction).set(eq(document), data.capture(), any(SetOptions.class));
        assertThat((Map<String, Object>) data.getValue().get("syncLease"))
                .containsEntry("owner", "sync-a")
                .containsEntry("expiresAt", Timestamp.ofTimeSecondsAndNanos(NOW.plusSeconds(120).getEpochSecond(), 0));
    }

    @Test
    @SuppressWarnings("unchecked")
    void refreshTokenIsWrittenOnlyWhileTheConnectionIsStillConnected() {
        when(firestore.collection("providerConnections")).thenReturn(collection);
        when(collection.document("uid-1_GOOGLE_HEALTH")).thenReturn(document);
        when(snapshot.exists()).thenReturn(true);
        when(snapshot.getString("uid")).thenReturn("uid-1");
        FirestoreProviderConnectionRepository repository = new FirestoreProviderConnectionRepository(firestore);
        var token = new com.repocare.backend.firebase.document.EncryptedValue("k1", "iv", "ct");

        // GH-5: disconnected (or needs reauth) during the sync: the revoked token is not written back.
        for (String status : new String[] {"DISCONNECTED", "NEEDS_REAUTH"}) {
            when(snapshot.getString("status")).thenReturn(status);
            repository.updateRefreshToken("uid-1", "GOOGLE_HEALTH", token, NOW);
        }
        verify(transaction, never()).set(eq(document), any(Map.class), any(SetOptions.class));
        verify(document, never()).set(any(Map.class), any(SetOptions.class));

        when(snapshot.getString("status")).thenReturn("CONNECTED");
        repository.updateRefreshToken("uid-1", "GOOGLE_HEALTH", token, NOW);
        ArgumentCaptor<Map<String, Object>> data = ArgumentCaptor.forClass(Map.class);
        verify(transaction).set(eq(document), data.capture(), any(SetOptions.class));
        assertThat(data.getValue()).containsKey("encryptedRefreshToken").containsKey("updatedAt");
    }

    @Test
    @SuppressWarnings("unchecked")
    void metricCheckpointsRoundTripIncludingReconciledThroughAndLegacyStates() {
        when(firestore.collection("providerConnections")).thenReturn(collection);
        when(collection.document("uid-1_GOOGLE_HEALTH")).thenReturn(document);
        when(document.set(any(Map.class), any(SetOptions.class))).thenReturn(ApiFutures.immediateFuture(null));
        FirestoreProviderConnectionRepository repository = new FirestoreProviderConnectionRepository(firestore);
        Instant reconciled = NOW.minusSeconds(86_400);

        repository.updateMetricState("uid-1", "GOOGLE_HEALTH", "heart_rate_samples",
                new com.repocare.backend.firebase.document.ProviderConnectionDocument.MetricSyncState("HAS_DATA",
                        "google-wearables", NOW, NOW, NOW, null, 24L, reconciled), NOW);

        ArgumentCaptor<Map<String, Object>> data = ArgumentCaptor.forClass(Map.class);
        verify(document).set(data.capture(), any(SetOptions.class));
        Map<String, Object> metric = (Map<String, Object>) ((Map<String, Object>) data.getValue().get("metrics"))
                .get("heart_rate_samples");
        assertThat(metric).containsEntry("reconciledThrough",
                Timestamp.ofTimeSecondsAndNanos(reconciled.getEpochSecond(), 0));

        when(document.get()).thenReturn(ApiFutures.immediateFuture(snapshot));
        when(snapshot.exists()).thenReturn(true);
        when(snapshot.getData()).thenReturn(Map.of("uid", "uid-1", "provider", "GOOGLE_HEALTH", "status", "CONNECTED",
                "metrics", Map.of("heart_rate_samples", metric, "steps", Map.of("availability", "HAS_DATA"))));
        var stored = repository.find("uid-1", "GOOGLE_HEALTH").orElseThrow().metrics();
        assertThat(stored.get("heart_rate_samples").reconciledThrough()).isEqualTo(reconciled);
        // States written before the field existed read as null (the sync then re-reads one settle window).
        assertThat(stored.get("steps").reconciledThrough()).isNull();
    }

    @Test
    void providerConnectionFromAnotherUserIsNeverReturned() {
        when(firestore.collection("providerConnections")).thenReturn(collection);
        when(collection.document("uid-1_GOOGLE_HEALTH")).thenReturn(document);
        when(document.get()).thenReturn(ApiFutures.immediateFuture(snapshot));
        when(snapshot.exists()).thenReturn(true);
        when(snapshot.getData()).thenReturn(Map.of("uid", "uid-2", "provider", "GOOGLE_HEALTH", "status", "CONNECTED"));

        assertThat(new FirestoreProviderConnectionRepository(firestore).find("uid-1", "GOOGLE_HEALTH")).isEmpty();
    }
}
