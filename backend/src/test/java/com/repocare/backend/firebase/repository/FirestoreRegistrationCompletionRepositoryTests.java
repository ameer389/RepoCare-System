package com.repocare.backend.firebase.repository;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.google.api.core.ApiFutures;
import com.google.cloud.firestore.CollectionReference;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.SetOptions;
import com.google.cloud.firestore.WriteBatch;
import com.google.cloud.firestore.WriteResult;
import com.repocare.backend.firebase.FirestorePersistenceException;
import com.repocare.backend.firebase.document.HealthProfileDocument;
import com.repocare.backend.firebase.document.UserDocument;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.ExecutionException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class FirestoreRegistrationCompletionRepositoryTests {

    private static final String UID = "firebase-uid-123";

    private Firestore firestore;
    private CollectionReference usersCollection;
    private CollectionReference healthProfilesCollection;
    private DocumentReference userDocumentReference;
    private DocumentReference healthProfileDocumentReference;
    private WriteBatch writeBatch;
    private FirestoreRegistrationCompletionRepository repository;

    @BeforeEach
    void setUp() {
        firestore = mock(Firestore.class);
        usersCollection = mock(CollectionReference.class);
        healthProfilesCollection = mock(CollectionReference.class);
        userDocumentReference = mock(DocumentReference.class);
        healthProfileDocumentReference = mock(DocumentReference.class);
        writeBatch = mock(WriteBatch.class);

        when(firestore.collection("users")).thenReturn(usersCollection);
        when(firestore.collection("healthProfiles")).thenReturn(healthProfilesCollection);
        when(usersCollection.document(UID)).thenReturn(userDocumentReference);
        when(healthProfilesCollection.document(UID)).thenReturn(healthProfileDocumentReference);
        when(firestore.batch()).thenReturn(writeBatch);
        when(writeBatch.set(eq(userDocumentReference), anyMap(), eq(SetOptions.merge()))).thenReturn(writeBatch);
        when(writeBatch.set(eq(healthProfileDocumentReference), anyMap())).thenReturn(writeBatch);

        repository = new FirestoreRegistrationCompletionRepository(firestore);
    }

    @Test
    void completeRegistrationMergesUserWithoutWipingNotificationRegistrations() {
        when(writeBatch.commit()).thenReturn(ApiFutures.immediateFuture(List.of(mock(WriteResult.class))));

        repository.completeRegistration(userDocument(), healthProfileDocument());

        verify(firestore).batch();
        verify(usersCollection).document(UID);
        verify(healthProfilesCollection).document(UID);
        verify(writeBatch).set(eq(userDocumentReference), org.mockito.ArgumentMatchers.argThat(data ->
                UID.equals(data.get("uid"))
                        && Boolean.TRUE.equals(data.get("profileCompleted"))
                        && !data.containsKey("notificationRegistrations")), eq(SetOptions.merge()));
        verify(writeBatch).set(eq(healthProfileDocumentReference), org.mockito.ArgumentMatchers.argThat(data ->
                UID.equals(data.get("uid")) && "MALE".equals(data.get("gender"))));
        verify(writeBatch).commit();
    }

    @Test
    void completeRegistrationThrowsWhenBatchCommitFails() {
        when(writeBatch.commit()).thenReturn(ApiFutures.immediateFailedFuture(
                new ExecutionException("batch failed", new RuntimeException("write failed"))));

        assertThatThrownBy(() -> repository.completeRegistration(userDocument(), healthProfileDocument()))
                .isInstanceOf(FirestorePersistenceException.class)
                .hasMessage("Failed to complete registration.");
    }

    private UserDocument userDocument() {
        Instant now = Instant.parse("2026-08-21T10:20:30Z");
        return new UserDocument(
                UID,
                "user@example.com",
                "Ahmed Ali",
                null,
                true,
                now,
                now);
    }

    private HealthProfileDocument healthProfileDocument() {
        return new HealthProfileDocument(
                UID,
                22,
                "MALE",
                175.0,
                70.0,
                List.of("HYPERTENSION"),
                List.of("MONITOR_VITAL_SIGNS"),
                List.of(),
                List.of(),
                Instant.parse("2026-08-21T10:20:30Z"));
    }
}
