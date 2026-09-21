package com.repocare.backend.firebase.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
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
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class FirestoreNotificationRegistrationRepositoryTests {

    private static final Instant FIRST = Instant.parse("2026-09-20T10:00:00Z");
    private static final Instant LATER = Instant.parse("2026-09-21T10:00:00Z");

    private final Firestore firestore = mock(Firestore.class);
    private final CollectionReference collection = mock(CollectionReference.class);
    private final DocumentReference firstUser = mock(DocumentReference.class);
    private final DocumentReference secondUser = mock(DocumentReference.class);
    private final Transaction transaction = mock(Transaction.class);
    private final Map<String, Map<String, Object>> userData = new HashMap<>();
    private FirestoreNotificationRegistrationRepository repository;

    @BeforeEach
    void setUp() {
        when(firestore.collection("users")).thenReturn(collection);
        when(collection.document("uid-1")).thenReturn(firstUser);
        when(collection.document("uid-2")).thenReturn(secondUser);
        when(transaction.get(any(DocumentReference.class))).thenAnswer(invocation ->
                ApiFutures.immediateFuture(snapshot(dataFor(invocation.getArgument(0)))));
        when(firstUser.get()).thenAnswer(invocation -> ApiFutures.immediateFuture(snapshot(userData.get("uid-1"))));
        when(secondUser.get()).thenAnswer(invocation -> ApiFutures.immediateFuture(snapshot(userData.get("uid-2"))));
        when(transaction.set(any(DocumentReference.class), any(), any(SetOptions.class)))
                .thenAnswer(invocation -> {
                    DocumentReference reference = invocation.getArgument(0);
                    @SuppressWarnings("unchecked")
                    Map<String, Object> update = invocation.getArgument(1);
                    String uid = reference == firstUser ? "uid-1" : "uid-2";
                    Map<String, Object> merged = new HashMap<>(userData.getOrDefault(uid, Map.of()));
                    merged.putAll(update);
                    userData.put(uid, merged);
                    assertThat(invocation.getArgument(2, SetOptions.class)).isEqualTo(SetOptions.merge());
                    return transaction;
                });
        when(firestore.runTransaction(any())).thenAnswer(invocation -> {
            @SuppressWarnings("unchecked")
            Transaction.Function<Object> function = invocation.getArgument(0);
            return ApiFutures.immediateFuture(function.updateCallback(transaction));
        });
        repository = new FirestoreNotificationRegistrationRepository(firestore);
    }

    @Test
    void firstRegistrationCreatesEmbeddedItemWithoutReplacingUserFields() {
        userData.put("uid-1", new HashMap<>(Map.of("uid", "uid-1", "displayName", "User")));

        repository.upsert("uid-1", "installation-a", "token-a", "ANDROID", FIRST);

        assertThat(repository.findByUid("uid-1")).containsExactly(
                new NotificationRegistration("installation-a", "token-a", "ANDROID", FIRST, FIRST));
        assertThat(repository.findByUid("uid-1").get(0).toString()).doesNotContain("token-a");
        assertThat(userData.get("uid-1")).containsEntry("displayName", "User");
        assertThat(userData.get("uid-1")).containsKey("notificationRegistrations");
    }

    @Test
    void sameInstallationRotatesTokenAndPlatformWithoutChangingCreatedAtOrDuplicating() {
        repository.upsert("uid-1", "installation-a", "old-token", "ANDROID", FIRST);

        repository.upsert("uid-1", "installation-a", "new-token", "IOS", LATER);

        assertThat(repository.findByUid("uid-1")).containsExactly(
                new NotificationRegistration("installation-a", "new-token", "IOS", FIRST, LATER));
    }

    @Test
    void differentInstallationsAppendUntilFiveAndSixthEvictsOldestUpdatedAt() {
        for (int index = 1; index <= 5; index++) {
            repository.upsert("uid-1", "installation-" + index, "token-" + index, "ANDROID",
                    FIRST.plusSeconds(index));
        }
        assertThat(repository.findByUid("uid-1")).hasSize(5);

        repository.upsert("uid-1", "installation-6", "token-6", "ANDROID", LATER);

        assertThat(repository.findByUid("uid-1")).extracting(NotificationRegistration::installationId)
                .containsExactly("installation-2", "installation-3", "installation-4", "installation-5",
                        "installation-6");
    }

    @Test
    void evictionUsesOldestCreatedAtThenLexicalInstallationIdForTies() {
        seed("uid-1", List.of(
                item("z", FIRST, LATER),
                item("b", FIRST, LATER),
                item("a", FIRST, LATER),
                item("0-newer-created", FIRST.plusSeconds(1), LATER),
                item("newer-updated", FIRST, LATER.plusSeconds(1))));

        repository.upsert("uid-1", "sixth", "new-token", "ANDROID", LATER.plusSeconds(2));

        assertThat(repository.findByUid("uid-1")).extracting(NotificationRegistration::installationId)
                .containsExactly("z", "b", "0-newer-created", "newer-updated", "sixth");
    }

    @Test
    void existingLegacyDuplicateInstallationIsCollapsedOnRotation() {
        seed("uid-1", List.of(item("a", FIRST, FIRST),
                item("a", FIRST.plusSeconds(1), LATER)));

        repository.upsert("uid-1", "a", "rotated-token", "ANDROID", LATER.plusSeconds(1));

        assertThat(repository.findByUid("uid-1")).containsExactly(
                new NotificationRegistration("a", "rotated-token", "ANDROID", FIRST, LATER.plusSeconds(1)));
    }

    @Test
    void deleteRemovesOnlySelectedInstallationAndIsIdempotent() {
        repository.upsert("uid-1", "a", "token-a", "ANDROID", FIRST);
        repository.upsert("uid-1", "b", "token-b", "ANDROID", FIRST);

        repository.delete("uid-1", "a");
        repository.delete("uid-1", "a");

        assertThat(repository.findByUid("uid-1")).extracting(NotificationRegistration::installationId)
                .containsExactly("b");
    }

    @Test
    void oneUsersRegistrationCannotAffectAnotherUsersDocument() {
        repository.upsert("uid-1", "same-id", "first-token", "ANDROID", FIRST);
        repository.upsert("uid-2", "same-id", "second-token", "ANDROID", FIRST);

        repository.delete("uid-1", "same-id");

        assertThat(repository.findByUid("uid-1")).isEmpty();
        assertThat(repository.findByUid("uid-2")).containsExactly(
                new NotificationRegistration("same-id", "second-token", "ANDROID", FIRST, FIRST));
    }

    @Test
    void conditionalCleanupRemovesOnlyTheStillMatchingStoredToken() {
        repository.upsert("uid-1", "a", "old-token", "ANDROID", FIRST);
        repository.deleteIfTokenMatches("uid-1", "a", "old-token");
        assertThat(repository.findByUid("uid-1")).isEmpty();

        repository.upsert("uid-1", "a", "refreshed-token", "ANDROID", LATER);
        repository.deleteIfTokenMatches("uid-1", "a", "old-token");
        assertThat(repository.findByUid("uid-1")).extracting(NotificationRegistration::fcmToken)
                .containsExactly("refreshed-token");
    }

    @Test
    void malformedLegacyEntriesAndTimestampsDoNotCrashReadOrUpsert() {
        List<Object> entries = new ArrayList<>();
        entries.add("not-a-map");
        entries.add(Map.of("installationId", "missing-token", "platform", "ANDROID"));
        entries.add(Map.of("installationId", "legacy", "fcmToken", "token", "platform", "ANDROID",
                "createdAt", "bad-date", "updatedAt", "bad-date"));
        userData.put("uid-1", new HashMap<>(Map.of("uid", "uid-1", "notificationRegistrations", entries)));

        assertThat(repository.findByUid("uid-1")).containsExactly(
                new NotificationRegistration("legacy", "token", "ANDROID", Instant.EPOCH, Instant.EPOCH));

        repository.upsert("uid-1", "new", "new-token", "ANDROID", LATER);

        assertThat(repository.findByUid("uid-1")).hasSize(2);
    }

    @Test
    void absentUsersDocumentCanReceiveRegistrationAndMissingDeleteIsNoOp() {
        assertThat(repository.findByUid("uid-1")).isEmpty();
        repository.delete("uid-1", "missing");
        assertThat(userData).doesNotContainKey("uid-1");

        repository.upsert("uid-1", "a", "token", "ANDROID", FIRST);
        assertThat(userData.get("uid-1")).containsEntry("uid", "uid-1");
    }

    private Map<String, Object> dataFor(DocumentReference reference) {
        return userData.get(reference == firstUser ? "uid-1" : "uid-2");
    }

    private DocumentSnapshot snapshot(Map<String, Object> data) {
        DocumentSnapshot snapshot = mock(DocumentSnapshot.class);
        when(snapshot.exists()).thenReturn(data != null);
        when(snapshot.getData()).thenReturn(data);
        return snapshot;
    }

    private void seed(String uid, List<Map<String, Object>> registrations) {
        userData.put(uid, new HashMap<>(Map.of("uid", uid, "notificationRegistrations", registrations)));
    }

    private Map<String, Object> item(String id, Instant createdAt, Instant updatedAt) {
        return Map.of(
                "installationId", id,
                "fcmToken", "token-" + id,
                "platform", "ANDROID",
                "createdAt", timestamp(createdAt),
                "updatedAt", timestamp(updatedAt));
    }

    private Timestamp timestamp(Instant instant) {
        return Timestamp.ofTimeSecondsAndNanos(instant.getEpochSecond(), instant.getNano());
    }
}
