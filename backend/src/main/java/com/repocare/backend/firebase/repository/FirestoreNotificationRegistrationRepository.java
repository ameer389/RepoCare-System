package com.repocare.backend.firebase.repository;

import com.google.cloud.Timestamp;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.SetOptions;
import com.repocare.backend.firebase.FirestorePersistenceException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ExecutionException;
import org.springframework.stereotype.Repository;

@Repository
public class FirestoreNotificationRegistrationRepository implements NotificationRegistrationRepository {

    private static final String COLLECTION_NAME = "users";
    private static final String FIELD_NAME = "notificationRegistrations";
    private static final int MAX_REGISTRATIONS = 5;
    private static final Comparator<NotificationRegistration> EVICTION_ORDER = Comparator
            .comparing(NotificationRegistration::updatedAt)
            .thenComparing(NotificationRegistration::createdAt)
            .thenComparing(NotificationRegistration::installationId);

    private final Firestore firestore;

    public FirestoreNotificationRegistrationRepository(Firestore firestore) {
        this.firestore = firestore;
    }

    @Override
    public void upsert(String uid, String installationId, String fcmToken, String platform, Instant now) {
        DocumentReference reference = document(uid);
        try {
            firestore.runTransaction(transaction -> {
                DocumentSnapshot snapshot = transaction.get(reference).get();
                List<NotificationRegistration> registrations = new ArrayList<>(readRegistrations(snapshot));
                Instant createdAt = registrations.stream()
                        .filter(registration -> installationId.equals(registration.installationId()))
                        .map(NotificationRegistration::createdAt)
                        .min(Comparator.naturalOrder())
                        .orElse(now);
                NotificationRegistration updated = new NotificationRegistration(
                        installationId, fcmToken, platform, createdAt, now);
                registrations.removeIf(registration -> installationId.equals(registration.installationId()));
                registrations.add(updated);
                while (registrations.size() > MAX_REGISTRATIONS) {
                    registrations.remove(registrations.stream().min(EVICTION_ORDER).orElseThrow());
                }
                transaction.set(reference, Map.of("uid", uid, FIELD_NAME, toFirestoreData(registrations)),
                        SetOptions.merge());
                return null;
            }).get();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new FirestorePersistenceException("Interrupted while saving notification registration.", exception);
        } catch (ExecutionException exception) {
            throw new FirestorePersistenceException("Failed to save notification registration.", exception);
        }
    }

    @Override
    public void delete(String uid, String installationId) {
        deleteMatching(uid, installationId, null);
    }

    @Override
    public void deleteIfTokenMatches(String uid, String installationId, String failedToken) {
        Objects.requireNonNull(failedToken, "failedToken must not be null");
        deleteMatching(uid, installationId, failedToken);
    }

    @Override
    public List<NotificationRegistration> findByUid(String uid) {
        try {
            return List.copyOf(readRegistrations(document(uid).get().get()));
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new FirestorePersistenceException("Interrupted while reading notification registrations.", exception);
        } catch (ExecutionException exception) {
            throw new FirestorePersistenceException("Failed to read notification registrations.", exception);
        }
    }

    private void deleteMatching(String uid, String installationId, String expectedToken) {
        DocumentReference reference = document(uid);
        try {
            firestore.runTransaction(transaction -> {
                DocumentSnapshot snapshot = transaction.get(reference).get();
                if (!snapshot.exists()) {
                    return null;
                }
                List<NotificationRegistration> registrations = new ArrayList<>(readRegistrations(snapshot));
                boolean removed = registrations.removeIf(registration ->
                        installationId.equals(registration.installationId())
                                && (expectedToken == null || expectedToken.equals(registration.fcmToken())));
                if (removed) {
                    transaction.set(reference, Map.of(FIELD_NAME, toFirestoreData(registrations)),
                            SetOptions.merge());
                }
                return null;
            }).get();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new FirestorePersistenceException("Interrupted while deleting notification registration.", exception);
        } catch (ExecutionException exception) {
            throw new FirestorePersistenceException("Failed to delete notification registration.", exception);
        }
    }

    private DocumentReference document(String uid) {
        if (uid == null || uid.isBlank()) {
            throw new IllegalArgumentException("Firebase UID is required.");
        }
        return firestore.collection(COLLECTION_NAME).document(uid);
    }

    private List<NotificationRegistration> readRegistrations(DocumentSnapshot snapshot) {
        if (!snapshot.exists() || snapshot.getData() == null) {
            return List.of();
        }
        Object stored = snapshot.getData().get(FIELD_NAME);
        if (!(stored instanceof List<?> entries)) {
            return List.of();
        }
        List<NotificationRegistration> registrations = new ArrayList<>();
        for (Object entry : entries) {
            if (!(entry instanceof Map<?, ?> data)) {
                continue;
            }
            String installationId = nonblankString(data.get("installationId"));
            String fcmToken = nonblankString(data.get("fcmToken"));
            String platform = nonblankString(data.get("platform"));
            if (installationId == null || fcmToken == null || platform == null) {
                continue;
            }
            Instant createdAt = toInstant(data.get("createdAt"));
            Instant updatedAt = toInstant(data.get("updatedAt"));
            // Keep otherwise usable legacy entries, but rank missing/bad dates oldest for eviction.
            registrations.add(new NotificationRegistration(installationId, fcmToken, platform,
                    createdAt == null ? Instant.EPOCH : createdAt,
                    updatedAt == null ? Instant.EPOCH : updatedAt));
        }
        return registrations;
    }

    private String nonblankString(Object value) {
        return value instanceof String text && !text.isBlank() ? text : null;
    }

    private Instant toInstant(Object value) {
        if (value instanceof Timestamp timestamp) {
            return Instant.ofEpochSecond(timestamp.getSeconds(), timestamp.getNanos());
        }
        return null;
    }

    private List<Map<String, Object>> toFirestoreData(List<NotificationRegistration> registrations) {
        return registrations.stream().map(registration -> {
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("installationId", registration.installationId());
            data.put("fcmToken", registration.fcmToken());
            data.put("platform", registration.platform());
            data.put("createdAt", toTimestamp(registration.createdAt()));
            data.put("updatedAt", toTimestamp(registration.updatedAt()));
            return data;
        }).toList();
    }

    private Timestamp toTimestamp(Instant instant) {
        return Timestamp.ofTimeSecondsAndNanos(instant.getEpochSecond(), instant.getNano());
    }

}
