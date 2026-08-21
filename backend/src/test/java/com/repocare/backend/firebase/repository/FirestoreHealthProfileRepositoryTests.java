package com.repocare.backend.firebase.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.google.api.core.ApiFutures;
import com.google.cloud.Timestamp;
import com.google.cloud.firestore.CollectionReference;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.WriteResult;
import com.repocare.backend.firebase.document.HealthProfileDocument;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class FirestoreHealthProfileRepositoryTests {

    private static final String UID = "firebase-uid-123";

    private Firestore firestore;
    private CollectionReference collectionReference;
    private DocumentReference documentReference;
    private FirestoreHealthProfileRepository repository;

    @BeforeEach
    void setUp() {
        firestore = mock(Firestore.class);
        collectionReference = mock(CollectionReference.class);
        documentReference = mock(DocumentReference.class);

        when(firestore.collection("healthProfiles")).thenReturn(collectionReference);
        when(collectionReference.document(UID)).thenReturn(documentReference);

        repository = new FirestoreHealthProfileRepository(firestore);
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    void saveStoresHealthProfileDocumentAtFirebaseUid() {
        Instant updatedAt = Instant.parse("2026-08-21T10:20:30Z");
        HealthProfileDocument healthProfileDocument = new HealthProfileDocument(
                UID,
                22,
                "MALE",
                175.0,
                70.0,
                List.of("Hypertension"),
                List.of("Monitor Blood Pressure"),
                List.of("Peanuts"),
                List.of("Amlodipine"),
                updatedAt);

        when(documentReference.set(anyMap())).thenReturn(ApiFutures.immediateFuture(mock(WriteResult.class)));

        HealthProfileDocument saved = repository.save(healthProfileDocument);

        assertThat(saved).isSameAs(healthProfileDocument);
        verify(firestore).collection("healthProfiles");
        verify(collectionReference).document(UID);

        ArgumentCaptor<Map<String, Object>> dataCaptor = ArgumentCaptor.forClass((Class) Map.class);
        verify(documentReference).set(dataCaptor.capture());

        Map<String, Object> data = dataCaptor.getValue();
        assertThat(data)
                .containsEntry("uid", UID)
                .containsEntry("age", 22)
                .containsEntry("gender", "MALE")
                .containsEntry("heightCm", 175.0)
                .containsEntry("weightKg", 70.0)
                .containsEntry("chronicConditions", List.of("Hypertension"))
                .containsEntry("healthGoals", List.of("Monitor Blood Pressure"))
                .containsEntry("allergies", List.of("Peanuts"))
                .containsEntry("medications", List.of("Amlodipine"));
        assertThat(data.get("updatedAt")).isInstanceOf(Timestamp.class);
    }

    @Test
    void findByUidReturnsMappedHealthProfileDocument() {
        Instant updatedAt = Instant.parse("2026-08-21T10:20:30Z");
        DocumentSnapshot snapshot = mock(DocumentSnapshot.class);

        when(documentReference.get()).thenReturn(ApiFutures.immediateFuture(snapshot));
        when(snapshot.exists()).thenReturn(true);
        when(snapshot.getId()).thenReturn(UID);
        when(snapshot.getData()).thenReturn(Map.of(
                "uid", "stale-stored-uid",
                "age", 22L,
                "gender", "MALE",
                "heightCm", 175L,
                "weightKg", 70.5,
                "chronicConditions", List.of("Hypertension"),
                "healthGoals", List.of("Monitor Blood Pressure"),
                "allergies", List.of("Peanuts"),
                "medications", List.of("Amlodipine"),
                "updatedAt", Timestamp.ofTimeSecondsAndNanos(updatedAt.getEpochSecond(), updatedAt.getNano())));

        Optional<HealthProfileDocument> result = repository.findByUid(UID);

        assertThat(result).isPresent();
        assertThat(result.get().getUid()).isEqualTo(UID);
        assertThat(result.get().getAge()).isEqualTo(22);
        assertThat(result.get().getGender()).isEqualTo("MALE");
        assertThat(result.get().getHeightCm()).isEqualTo(175.0);
        assertThat(result.get().getWeightKg()).isEqualTo(70.5);
        assertThat(result.get().getChronicConditions()).containsExactly("Hypertension");
        assertThat(result.get().getHealthGoals()).containsExactly("Monitor Blood Pressure");
        assertThat(result.get().getUpdatedAt()).isEqualTo(updatedAt);
    }

    @Test
    void existsByUidUsesFirebaseUidDocument() {
        DocumentSnapshot snapshot = mock(DocumentSnapshot.class);

        when(documentReference.get()).thenReturn(ApiFutures.immediateFuture(snapshot));
        when(snapshot.exists()).thenReturn(false);

        boolean exists = repository.existsByUid(UID);

        assertThat(exists).isFalse();
        verify(collectionReference).document(UID);
    }
}
