package com.repocare.backend.firebase.repository;

import com.google.cloud.Timestamp;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.SetOptions;
import com.repocare.backend.firebase.FirestorePersistenceException;
import com.repocare.backend.firebase.document.UserDocument;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import org.springframework.stereotype.Repository;

@Repository
public class FirestoreUserRepository implements UserRepository {

    private static final String COLLECTION_NAME = "users";

    private final Firestore firestore;

    public FirestoreUserRepository(Firestore firestore) {
        this.firestore = firestore;
    }

    @Override
    public Optional<UserDocument> findByUid(String uid) {
        DocumentSnapshot snapshot = getDocument(uid);

        if (!snapshot.exists()) {
            return Optional.empty();
        }

        return Optional.of(toDocument(snapshot.getId(), snapshot.getData()));
    }

    @Override
    public boolean existsByUid(String uid) {
        return getDocument(uid).exists();
    }

    @Override
    public UserDocument save(UserDocument userDocument) {
        try {
            document(userDocument.getUid()).set(toFirestoreData(userDocument), SetOptions.merge()).get();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new FirestorePersistenceException("Interrupted while saving user document.", exception);
        } catch (ExecutionException exception) {
            throw new FirestorePersistenceException("Failed to save user document.", exception);
        }

        return userDocument;
    }

    private DocumentSnapshot getDocument(String uid) {
        try {
            return document(uid).get().get();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new FirestorePersistenceException("Interrupted while reading user document.", exception);
        } catch (ExecutionException exception) {
            throw new FirestorePersistenceException("Failed to read user document.", exception);
        }
    }

    private DocumentReference document(String uid) {
        if (uid == null || uid.isBlank()) {
            throw new IllegalArgumentException("Firebase UID is required.");
        }

        return firestore.collection(COLLECTION_NAME).document(uid);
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

    private UserDocument toDocument(String uid, Map<String, Object> data) {
        if (data == null) {
            throw new FirestorePersistenceException("User document data is empty.");
        }

        return new UserDocument(
                uid,
                (String) data.get("email"),
                (String) data.get("displayName"),
                (String) data.get("photoUrl"),
                (Boolean) data.get("profileCompleted"),
                toInstant(data.get("createdAt")),
                toInstant(data.get("updatedAt")));
    }

    private Timestamp toTimestamp(Instant instant) {
        if (instant == null) {
            return null;
        }

        return Timestamp.ofTimeSecondsAndNanos(instant.getEpochSecond(), instant.getNano());
    }

    private Instant toInstant(Object value) {
        if (value instanceof Timestamp timestamp) {
            return Instant.ofEpochSecond(timestamp.getSeconds(), timestamp.getNanos());
        }

        return null;
    }
}
