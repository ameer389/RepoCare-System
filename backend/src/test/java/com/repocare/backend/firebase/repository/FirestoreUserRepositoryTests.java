package com.repocare.backend.firebase.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.google.api.core.ApiFutures;
import com.google.cloud.Timestamp;
import com.google.cloud.firestore.CollectionReference;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.SetOptions;
import com.google.cloud.firestore.WriteResult;
import com.repocare.backend.firebase.document.UserDocument;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class FirestoreUserRepositoryTests {

    private static final String UID = "firebase-uid-123";

    private Firestore firestore;
    private CollectionReference collectionReference;
    private DocumentReference documentReference;
    private FirestoreUserRepository repository;

    @BeforeEach
    void setUp() {
        firestore = mock(Firestore.class);
        collectionReference = mock(CollectionReference.class);
        documentReference = mock(DocumentReference.class);

        when(firestore.collection("users")).thenReturn(collectionReference);
        when(collectionReference.document(UID)).thenReturn(documentReference);

        repository = new FirestoreUserRepository(firestore);
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    void saveMergesUserFieldsWithoutWipingUnrelatedNotificationRegistrations() {
        Instant createdAt = Instant.parse("2026-08-21T10:15:30Z");
        Instant updatedAt = Instant.parse("2026-08-21T10:20:30Z");
        UserDocument userDocument = new UserDocument(
                UID,
                "user@example.com",
                "Repo Care",
                "https://example.com/photo.png",
                true,
                createdAt,
                updatedAt);

        when(documentReference.set(anyMap(), eq(SetOptions.merge())))
                .thenReturn(ApiFutures.immediateFuture(mock(WriteResult.class)));

        UserDocument saved = repository.save(userDocument);

        assertThat(saved).isSameAs(userDocument);
        verify(firestore).collection("users");
        verify(collectionReference).document(UID);

        ArgumentCaptor<Map<String, Object>> dataCaptor = ArgumentCaptor.forClass((Class) Map.class);
        verify(documentReference).set(dataCaptor.capture(), eq(SetOptions.merge()));

        Map<String, Object> data = dataCaptor.getValue();
        assertThat(data)
                .containsEntry("uid", UID)
                .containsEntry("email", "user@example.com")
                .containsEntry("displayName", "Repo Care")
                .containsEntry("photoUrl", "https://example.com/photo.png")
                .containsEntry("profileCompleted", true);
        assertThat(data.get("createdAt")).isInstanceOf(Timestamp.class);
        assertThat(data.get("updatedAt")).isInstanceOf(Timestamp.class);
        assertThat(data).doesNotContainKey("notificationRegistrations");
    }

    @Test
    void findByUidReturnsMappedUserDocument() {
        Instant createdAt = Instant.parse("2026-08-21T10:15:30Z");
        Instant updatedAt = Instant.parse("2026-08-21T10:20:30Z");
        DocumentSnapshot snapshot = mock(DocumentSnapshot.class);

        when(documentReference.get()).thenReturn(ApiFutures.immediateFuture(snapshot));
        when(snapshot.exists()).thenReturn(true);
        when(snapshot.getId()).thenReturn(UID);
        when(snapshot.getData()).thenReturn(Map.of(
                "uid", "stale-stored-uid",
                "email", "user@example.com",
                "displayName", "Repo Care",
                "photoUrl", "https://example.com/photo.png",
                "profileCompleted", true,
                "createdAt", Timestamp.ofTimeSecondsAndNanos(createdAt.getEpochSecond(), createdAt.getNano()),
                "updatedAt", Timestamp.ofTimeSecondsAndNanos(updatedAt.getEpochSecond(), updatedAt.getNano())));

        Optional<UserDocument> result = repository.findByUid(UID);

        assertThat(result).isPresent();
        assertThat(result.get().getUid()).isEqualTo(UID);
        assertThat(result.get().getEmail()).isEqualTo("user@example.com");
        assertThat(result.get().getDisplayName()).isEqualTo("Repo Care");
        assertThat(result.get().getProfileCompleted()).isTrue();
        assertThat(result.get().getCreatedAt()).isEqualTo(createdAt);
        assertThat(result.get().getUpdatedAt()).isEqualTo(updatedAt);
    }

    @Test
    void existsByUidUsesFirebaseUidDocument() {
        DocumentSnapshot snapshot = mock(DocumentSnapshot.class);

        when(documentReference.get()).thenReturn(ApiFutures.immediateFuture(snapshot));
        when(snapshot.exists()).thenReturn(true);

        boolean exists = repository.existsByUid(UID);

        assertThat(exists).isTrue();
        verify(collectionReference).document(UID);
    }
}
