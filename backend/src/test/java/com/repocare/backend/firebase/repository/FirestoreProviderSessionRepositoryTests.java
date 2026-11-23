package com.repocare.backend.firebase.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.google.api.core.ApiFutures;
import com.google.cloud.firestore.CollectionReference;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.FieldValue;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.SetOptions;
import com.google.cloud.firestore.Transaction;
import com.repocare.backend.firebase.document.EncryptedValue;
import com.repocare.backend.firebase.document.OAuthStateDocument;
import com.repocare.backend.firebase.document.ProviderConnectionDocument;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * Regression tests for the shared provider-repository extensions added for Medtronic ({@code encryptedSession},
 * {@code encryptedContext}, compare-and-set). Google Health documents must keep their exact shape.
 */
class FirestoreProviderSessionRepositoryTests {

    private static final Instant NOW = Instant.parse("2026-11-21T10:00:00Z");
    private static final EncryptedValue TOKEN = new EncryptedValue("k1", "iv-token", "ct-token");
    private static final EncryptedValue SESSION = new EncryptedValue("m1", "iv-session", "ct-session");
    private static final EncryptedValue NEWER = new EncryptedValue("m1", "iv-newer", "ct-newer");

    private final Firestore firestore = mock(Firestore.class);
    private final CollectionReference collection = mock(CollectionReference.class);
    private final DocumentReference document = mock(DocumentReference.class);
    private final DocumentSnapshot snapshot = mock(DocumentSnapshot.class);
    private final Transaction transaction = mock(Transaction.class);

    @BeforeEach
    void setUp() {
        when(transaction.get(document)).thenReturn(ApiFutures.immediateFuture(snapshot));
        when(firestore.runTransaction(any())).thenAnswer(invocation -> {
            Transaction.Function<?> function = invocation.getArgument(0);
            return ApiFutures.immediateFuture(function.updateCallback(transaction));
        });
        when(firestore.collection(any())).thenReturn(collection);
        when(collection.document(any())).thenReturn(document);
        when(document.set(any(Map.class), any(SetOptions.class))).thenReturn(ApiFutures.immediateFuture(null));
        when(document.set(any(Map.class))).thenReturn(ApiFutures.immediateFuture(null));
    }

    private static Map<String, Object> encrypted(EncryptedValue value) {
        return Map.of("keyId", value.keyId(), "iv", value.iv(), "ciphertext", value.ciphertext());
    }

    // ---- record compatibility ----------------------------------------------------------------------------------

    @Test
    void theLegacyConstructorLeavesTheSessionEmptyAndIsConnectedUnchanged() {
        ProviderConnectionDocument googleHealth = new ProviderConnectionDocument("uid-1", "GOOGLE_HEALTH",
                "CONNECTED", "h1", null, null, TOKEN, null, null, null, null, null, null, NOW, null, NOW, NOW);

        assertThat(googleHealth.encryptedSession()).isNull();
        assertThat(googleHealth.isConnected()).isTrue();
        assertThat(new ProviderConnectionDocument("uid-1", "GOOGLE_HEALTH", "CONNECTED", "h1", null, null, null,
                null, null, null, null, null, null, NOW, null, NOW, NOW).isConnected()).isFalse();
        assertThat(new OAuthStateDocument("h", "uid-1", "GOOGLE_HEALTH", TOKEN, NOW, NOW).encryptedContext()).isNull();
    }

    // ---- providerConnections -----------------------------------------------------------------------------------

    @Test
    @SuppressWarnings("unchecked")
    void googleHealthSaveConnectedWritesNoSessionField() {
        when(snapshot.exists()).thenReturn(true);
        new FirestoreProviderConnectionRepository(firestore).saveConnected(new ProviderConnectionDocument(
                "uid-1", "GOOGLE_HEALTH", "CONNECTED", "h1", null, null, TOKEN, null, null, null, null, null, null,
                NOW, null, NOW, NOW));

        ArgumentCaptor<Map<String, Object>> data = ArgumentCaptor.forClass(Map.class);
        verify(transaction).set(eq(document), data.capture(), any(SetOptions.class));
        assertThat(data.getValue()).doesNotContainKey("encryptedSession");
        assertThat(data.getValue()).containsEntry("encryptedRefreshToken", encrypted(TOKEN));
    }

    @Test
    @SuppressWarnings("unchecked")
    void sessionProviderSaveConnectedWritesTheSealedSession() {
        when(snapshot.exists()).thenReturn(false);
        new FirestoreProviderConnectionRepository(firestore).saveConnected(new ProviderConnectionDocument(
                "uid-1", "MEDTRONIC", "CONNECTED", null, null, null, null, null, null, null, null, null, null,
                NOW, null, NOW, NOW, SESSION));

        ArgumentCaptor<Map<String, Object>> data = ArgumentCaptor.forClass(Map.class);
        verify(transaction).set(eq(document), data.capture(), any(SetOptions.class));
        assertThat(data.getValue()).containsEntry("encryptedSession", encrypted(SESSION));
        assertThat(data.getValue()).containsKey("createdAt");
    }

    @Test
    @SuppressWarnings("unchecked")
    void markNotConnectedDeletesTokenAndSessionButNothingElse() {
        new FirestoreProviderConnectionRepository(firestore).markNotConnected("uid-1", "MEDTRONIC",
                ProviderConnectionDocument.STATUS_DISCONNECTED, "USER_DISCONNECTED", NOW);

        ArgumentCaptor<Map<String, Object>> data = ArgumentCaptor.forClass(Map.class);
        verify(document).set(data.capture(), any(SetOptions.class));
        assertThat(data.getValue()).containsEntry("encryptedSession", FieldValue.delete())
                .containsEntry("encryptedRefreshToken", FieldValue.delete())
                .containsEntry("status", "DISCONNECTED")
                .doesNotContainKeys("metrics", "lastSyncAt", "pairedWearables", "dataDeletion");
        verify(firestore).collection("providerConnections");
        verify(collection).document("uid-1_MEDTRONIC");
    }

    @Test
    void findReadsTheSealedSession() {
        when(document.get()).thenReturn(ApiFutures.immediateFuture(snapshot));
        when(snapshot.exists()).thenReturn(true);
        when(snapshot.getData()).thenReturn(Map.of("uid", "uid-1", "provider", "MEDTRONIC", "status", "CONNECTED",
                "encryptedSession", encrypted(SESSION)));

        assertThat(new FirestoreProviderConnectionRepository(firestore).find("uid-1", "MEDTRONIC").orElseThrow()
                .encryptedSession()).isEqualTo(SESSION);
    }

    @Test
    void replaceEncryptedSessionWritesOnlyWhenStillConnectedWithTheExpectedSession() {
        FirestoreProviderConnectionRepository repository = new FirestoreProviderConnectionRepository(firestore);
        when(snapshot.exists()).thenReturn(true);
        when(snapshot.getString("uid")).thenReturn("uid-1");
        when(snapshot.getString("status")).thenReturn("CONNECTED");
        when(snapshot.get("encryptedSession")).thenReturn(encrypted(SESSION));

        assertThat(repository.replaceEncryptedSession("uid-1", "MEDTRONIC", SESSION, NEWER, NOW)).isTrue();
        verify(transaction).set(eq(document), any(Map.class), any(SetOptions.class));
    }

    @Test
    void replaceEncryptedSessionRefusesAfterReconnectDisconnectOrForeignOwner() {
        FirestoreProviderConnectionRepository repository = new FirestoreProviderConnectionRepository(firestore);
        when(snapshot.exists()).thenReturn(true);
        when(snapshot.getString("uid")).thenReturn("uid-1");

        // Reconnected meanwhile: a different session is stored.
        when(snapshot.getString("status")).thenReturn("CONNECTED");
        when(snapshot.get("encryptedSession")).thenReturn(encrypted(NEWER));
        assertThat(repository.replaceEncryptedSession("uid-1", "MEDTRONIC", SESSION, NEWER, NOW)).isFalse();

        // Disconnected meanwhile: session deleted.
        when(snapshot.getString("status")).thenReturn("DISCONNECTED");
        when(snapshot.get("encryptedSession")).thenReturn(null);
        assertThat(repository.replaceEncryptedSession("uid-1", "MEDTRONIC", SESSION, NEWER, NOW)).isFalse();

        // Document belongs to someone else.
        when(snapshot.getString("status")).thenReturn("CONNECTED");
        when(snapshot.get("encryptedSession")).thenReturn(encrypted(SESSION));
        when(snapshot.getString("uid")).thenReturn("uid-2");
        assertThat(repository.replaceEncryptedSession("uid-1", "MEDTRONIC", SESSION, NEWER, NOW)).isFalse();

        when(snapshot.exists()).thenReturn(false);
        assertThat(repository.replaceEncryptedSession("uid-1", "MEDTRONIC", SESSION, NEWER, NOW)).isFalse();

        verify(transaction, never()).set(eq(document), any(Map.class), any(SetOptions.class));
    }

    // ---- conditional reauth ----------------------------------------------------------------------------------

    private void storedConnection(String uid, String status, EncryptedValue session) {
        when(snapshot.exists()).thenReturn(true);
        when(snapshot.getString("uid")).thenReturn(uid);
        when(snapshot.getString("status")).thenReturn(status);
        when(snapshot.get("encryptedSession")).thenReturn(session == null ? null : encrypted(session));
    }

    @Test
    @SuppressWarnings("unchecked")
    void conditionalReauthWritesInsideTheTransactionWhenTheSessionStillMatches() {
        storedConnection("uid-1", "CONNECTED", SESSION);

        assertThat(new FirestoreProviderConnectionRepository(firestore).markNotConnectedIfSessionMatches("uid-1",
                "MEDTRONIC", SESSION, "NEEDS_REAUTH", "CARELINK_REAUTH_REQUIRED", NOW)).isTrue();

        ArgumentCaptor<Map<String, Object>> data = ArgumentCaptor.forClass(Map.class);
        verify(transaction).set(eq(document), data.capture(), any(SetOptions.class));
        assertThat(data.getValue()).containsEntry("status", "NEEDS_REAUTH")
                .containsEntry("statusReason", "CARELINK_REAUTH_REQUIRED")
                .containsEntry("encryptedSession", FieldValue.delete())
                .containsEntry("encryptedRefreshToken", FieldValue.delete())
                .doesNotContainKey("disconnectedAt");
        // Never a blind, non-transactional write.
        verify(document, never()).set(any(Map.class), any(SetOptions.class));
    }

    @Test
    void conditionalReauthIsDroppedAfterRotationReconnectDisconnectOrForeignOwner() {
        FirestoreProviderConnectionRepository repository = new FirestoreProviderConnectionRepository(firestore);

        storedConnection("uid-1", "CONNECTED", NEWER);         // rotated or reconnected meanwhile
        assertThat(repository.markNotConnectedIfSessionMatches("uid-1", "MEDTRONIC", SESSION, "NEEDS_REAUTH",
                "r", NOW)).isFalse();
        storedConnection("uid-1", "DISCONNECTED", null);       // disconnected meanwhile
        assertThat(repository.markNotConnectedIfSessionMatches("uid-1", "MEDTRONIC", SESSION, "NEEDS_REAUTH",
                "r", NOW)).isFalse();
        storedConnection("uid-1", "NEEDS_REAUTH", null);       // already marked
        assertThat(repository.markNotConnectedIfSessionMatches("uid-1", "MEDTRONIC", SESSION, "NEEDS_REAUTH",
                "r", NOW)).isFalse();
        storedConnection("uid-2", "CONNECTED", SESSION);       // foreign owner
        assertThat(repository.markNotConnectedIfSessionMatches("uid-1", "MEDTRONIC", SESSION, "NEEDS_REAUTH",
                "r", NOW)).isFalse();
        when(snapshot.exists()).thenReturn(false);
        assertThat(repository.markNotConnectedIfSessionMatches("uid-1", "MEDTRONIC", SESSION, "NEEDS_REAUTH",
                "r", NOW)).isFalse();

        verify(transaction, never()).set(eq(document), any(Map.class), any(SetOptions.class));
    }

    // ---- superseded completion -------------------------------------------------------------------------------

    private ProviderConnectionDocument medtronicConnection() {
        return new ProviderConnectionDocument("uid-1", "MEDTRONIC", "CONNECTED", null, null, null, null, null, null,
                null, null, null, null, NOW, null, NOW, NOW, SESSION);
    }

    @Test
    @SuppressWarnings("unchecked")
    void guardedSaveCreatesANewConnection() {
        when(snapshot.exists()).thenReturn(false);

        assertThat(new FirestoreProviderConnectionRepository(firestore)
                .saveConnectedIfNotSuperseded(medtronicConnection(), NOW.minusSeconds(30))).isTrue();

        ArgumentCaptor<Map<String, Object>> data = ArgumentCaptor.forClass(Map.class);
        verify(transaction).set(eq(document), data.capture(), any(SetOptions.class));
        assertThat(data.getValue()).containsKeys("createdAt", "encryptedSession").containsEntry("status", "CONNECTED");
    }

    @Test
    void guardedSaveWritesWhenNothingHappenedSinceTheAttemptStarted() {
        Instant issued = NOW.minusSeconds(30);
        when(snapshot.exists()).thenReturn(true);
        when(snapshot.getString("uid")).thenReturn("uid-1");
        when(snapshot.get("connectedAt")).thenReturn(timestampOf(issued.minusSeconds(3600)));
        when(snapshot.get("disconnectedAt")).thenReturn(null);

        assertThat(new FirestoreProviderConnectionRepository(firestore)
                .saveConnectedIfNotSuperseded(medtronicConnection(), issued)).isTrue();
        verify(transaction).set(eq(document), any(Map.class), any(SetOptions.class));
    }

    @Test
    void guardedSaveRefusesAfterANewerConnectADisconnectOrForeignOwner() {
        FirestoreProviderConnectionRepository repository = new FirestoreProviderConnectionRepository(firestore);
        Instant issued = NOW.minusSeconds(30);
        when(snapshot.exists()).thenReturn(true);
        when(snapshot.getString("uid")).thenReturn("uid-1");

        when(snapshot.get("connectedAt")).thenReturn(timestampOf(issued.plusSeconds(5)));
        assertThat(repository.saveConnectedIfNotSuperseded(medtronicConnection(), issued)).isFalse();

        when(snapshot.get("connectedAt")).thenReturn(timestampOf(issued.minusSeconds(3600)));
        when(snapshot.get("disconnectedAt")).thenReturn(timestampOf(issued.plusSeconds(5)));
        assertThat(repository.saveConnectedIfNotSuperseded(medtronicConnection(), issued)).isFalse();

        when(snapshot.get("disconnectedAt")).thenReturn(null);
        when(snapshot.getString("uid")).thenReturn("uid-2");
        assertThat(repository.saveConnectedIfNotSuperseded(medtronicConnection(), issued)).isFalse();

        verify(transaction, never()).set(eq(document), any(Map.class), any(SetOptions.class));
    }

    private static com.google.cloud.Timestamp timestampOf(Instant instant) {
        return com.google.cloud.Timestamp.ofTimeSecondsAndNanos(instant.getEpochSecond(), instant.getNano());
    }

    // ---- owner-scoped state consumption ----------------------------------------------------------------------

    private void storedState(String uid, String provider, Instant expiresAt) {
        when(snapshot.exists()).thenReturn(true);
        when(snapshot.getData()).thenReturn(Map.of("uid", uid, "provider", provider,
                "encryptedCodeVerifier", encrypted(TOKEN), "expiresAt", timestampOf(expiresAt)));
    }

    @Test
    void consumeOwnedReturnsAndDeletesAValidOwnedState() {
        storedState("uid-1", "MEDTRONIC", NOW.plusSeconds(60));

        assertThat(new FirestoreOAuthStateRepository(firestore).consumeOwned("hash-1", "uid-1", "MEDTRONIC", NOW))
                .hasValueSatisfying(state -> assertThat(state.uid()).isEqualTo("uid-1"));
        verify(transaction).delete(document);
    }

    @Test
    void consumeOwnedNeverDeletesAnotherUsersOrProvidersState() {
        FirestoreOAuthStateRepository repository = new FirestoreOAuthStateRepository(firestore);

        storedState("uid-1", "MEDTRONIC", NOW.plusSeconds(60));
        assertThat(repository.consumeOwned("hash-1", "uid-2", "MEDTRONIC", NOW)).isEmpty();
        storedState("uid-1", "GOOGLE_HEALTH", NOW.plusSeconds(60));
        assertThat(repository.consumeOwned("hash-1", "uid-1", "MEDTRONIC", NOW)).isEmpty();
        storedState("uid-1", "MEDTRONIC", NOW.minusSeconds(60));   // expired AND foreign: still untouched
        assertThat(repository.consumeOwned("hash-1", "uid-2", "MEDTRONIC", NOW)).isEmpty();
        when(snapshot.exists()).thenReturn(false);
        assertThat(repository.consumeOwned("hash-1", "uid-1", "MEDTRONIC", NOW)).isEmpty();

        verify(transaction, never()).delete(document);
    }

    @Test
    void consumeOwnedDeletesButRejectsAnExpiredOwnedState() {
        storedState("uid-1", "MEDTRONIC", NOW);   // expiresAt == now counts as expired

        assertThat(new FirestoreOAuthStateRepository(firestore).consumeOwned("hash-1", "uid-1", "MEDTRONIC", NOW))
                .isEmpty();
        verify(transaction).delete(document);
    }

    @Test
    void googleHealthConsumeKeepsItsOriginalSemantics() {
        // Unchanged method: deletes whatever exists, returns it only if unexpired.
        storedState("uid-1", "GOOGLE_HEALTH", NOW.plusSeconds(60));

        assertThat(new FirestoreOAuthStateRepository(firestore).consume("hash-1", NOW)).isPresent();
        verify(transaction).delete(document);
    }

    // ---- oauthStates -----------------------------------------------------------------------------------------

    @Test
    @SuppressWarnings("unchecked")
    void googleHealthStateWritesNoContextField() {
        new FirestoreOAuthStateRepository(firestore).save(
                new OAuthStateDocument("hash-1", "uid-1", "GOOGLE_HEALTH", TOKEN, NOW, NOW.plusSeconds(600)));

        ArgumentCaptor<Map<String, Object>> data = ArgumentCaptor.forClass(Map.class);
        verify(document).set(data.capture());
        assertThat(data.getValue()).doesNotContainKey("encryptedContext")
                .containsEntry("encryptedCodeVerifier", encrypted(TOKEN));
    }

    @Test
    @SuppressWarnings("unchecked")
    void sessionProviderStateRoundTripsItsSealedContext() {
        EncryptedValue context = new EncryptedValue("m1", "iv-ctx", "ct-ctx");
        FirestoreOAuthStateRepository repository = new FirestoreOAuthStateRepository(firestore);
        repository.save(new OAuthStateDocument("hash-1", "uid-1", "MEDTRONIC", TOKEN, NOW, NOW.plusSeconds(600),
                context));

        ArgumentCaptor<Map<String, Object>> data = ArgumentCaptor.forClass(Map.class);
        verify(document).set(data.capture());
        assertThat(data.getValue()).containsEntry("encryptedContext", encrypted(context));

        when(snapshot.exists()).thenReturn(true);
        when(snapshot.getData()).thenReturn(Map.of("uid", "uid-1", "provider", "MEDTRONIC",
                "encryptedCodeVerifier", encrypted(TOKEN), "encryptedContext", encrypted(context),
                "expiresAt", com.google.cloud.Timestamp.ofTimeSecondsAndNanos(NOW.plusSeconds(600).getEpochSecond(), 0)));
        assertThat(repository.consume("hash-1", NOW).orElseThrow().encryptedContext()).isEqualTo(context);
    }
}
