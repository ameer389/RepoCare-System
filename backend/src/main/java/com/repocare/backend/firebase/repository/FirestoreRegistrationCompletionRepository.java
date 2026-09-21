package com.repocare.backend.firebase.repository;

import com.google.cloud.Timestamp;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.SetOptions;
import com.google.cloud.firestore.WriteBatch;
import com.repocare.backend.firebase.FirestorePersistenceException;
import com.repocare.backend.firebase.document.HealthProfileDocument;
import com.repocare.backend.firebase.document.UserDocument;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import org.springframework.stereotype.Repository;

@Repository
public class FirestoreRegistrationCompletionRepository implements RegistrationCompletionRepository {

    private static final String USERS_COLLECTION = "users";
    private static final String HEALTH_PROFILES_COLLECTION = "healthProfiles";

    private final Firestore firestore;

    public FirestoreRegistrationCompletionRepository(Firestore firestore) {
        this.firestore = firestore;
    }

    @Override
    public void completeRegistration(UserDocument userDocument, HealthProfileDocument healthProfileDocument) {
        try {
            WriteBatch batch = firestore.batch();
            batch.set(document(USERS_COLLECTION, userDocument.getUid()),
                    toFirestoreData(userDocument), SetOptions.merge());
            batch.set(document(HEALTH_PROFILES_COLLECTION, healthProfileDocument.getUid()), toFirestoreData(healthProfileDocument));
            batch.commit().get();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new FirestorePersistenceException("Interrupted while completing registration.", exception);
        } catch (ExecutionException exception) {
            throw new FirestorePersistenceException("Failed to complete registration.", exception);
        }
    }

    private DocumentReference document(String collectionName, String uid) {
        if (uid == null || uid.isBlank()) {
            throw new IllegalArgumentException("Firebase UID is required.");
        }

        return firestore.collection(collectionName).document(uid);
    }

    private Map<String, Object> toFirestoreData(UserDocument userDocument) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("uid", userDocument.getUid());
        data.put("email", userDocument.getEmail());
        data.put("displayName", userDocument.getDisplayName());
        data.put("photoUrl", userDocument.getPhotoUrl());
        data.put("profileCompleted", userDocument.getProfileCompleted());
        data.put("createdAt", toTimestamp(userDocument.getCreatedAt()));
        data.put("updatedAt", toTimestamp(userDocument.getUpdatedAt()));
        return data;
    }

    private Map<String, Object> toFirestoreData(HealthProfileDocument healthProfileDocument) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("uid", healthProfileDocument.getUid());
        data.put("age", healthProfileDocument.getAge());
        data.put("gender", healthProfileDocument.getGender());
        data.put("heightCm", healthProfileDocument.getHeightCm());
        data.put("weightKg", healthProfileDocument.getWeightKg());
        data.put("chronicConditions", healthProfileDocument.getChronicConditions());
        data.put("healthGoals", healthProfileDocument.getHealthGoals());
        data.put("allergies", healthProfileDocument.getAllergies());
        data.put("medications", healthProfileDocument.getMedications());
        data.put("updatedAt", toTimestamp(healthProfileDocument.getUpdatedAt()));
        return data;
    }

    private Timestamp toTimestamp(Instant instant) {
        if (instant == null) {
            return null;
        }

        return Timestamp.ofTimeSecondsAndNanos(instant.getEpochSecond(), instant.getNano());
    }
}
