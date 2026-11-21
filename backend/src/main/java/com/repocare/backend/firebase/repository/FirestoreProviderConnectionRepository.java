package com.repocare.backend.firebase.repository;

import static com.repocare.backend.firebase.repository.FirestoreDocumentMapper.toInstant;
import static com.repocare.backend.firebase.repository.FirestoreDocumentMapper.toInteger;
import static com.repocare.backend.firebase.repository.FirestoreDocumentMapper.toStringValue;
import static com.repocare.backend.firebase.repository.FirestoreValues.await;
import static com.repocare.backend.firebase.repository.FirestoreValues.encrypted;
import static com.repocare.backend.firebase.repository.FirestoreValues.timestamp;
import static com.repocare.backend.firebase.repository.FirestoreValues.toEncrypted;
import static com.repocare.backend.firebase.repository.FirestoreValues.toLong;
import static com.repocare.backend.firebase.repository.FirestoreValues.toMap;
import static com.repocare.backend.firebase.repository.FirestoreValues.toStringList;

import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.FieldValue;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.SetOptions;
import com.repocare.backend.firebase.document.EncryptedValue;
import com.repocare.backend.firebase.document.ProviderConnectionDocument;
import com.repocare.backend.firebase.document.ProviderConnectionDocument.DataDeletionState;
import com.repocare.backend.firebase.document.ProviderConnectionDocument.MetricSyncState;
import com.repocare.backend.firebase.document.ProviderConnectionDocument.PairedWearable;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Repository;

@Repository
public class FirestoreProviderConnectionRepository implements ProviderConnectionRepository {

    static final String COLLECTION_NAME = "providerConnections";
    static final String LINKS_COLLECTION_NAME = "providerAccountLinks";

    private final Firestore firestore;

    public FirestoreProviderConnectionRepository(Firestore firestore) {
        this.firestore = firestore;
    }

    static String documentId(String uid, String provider) {
        return uid + "_" + provider;
    }

    static String linkId(String provider, String providerUserId) {
        return provider + "_" + providerUserId;
    }

    @Override
    public Optional<ProviderConnectionDocument> find(String uid, String provider) {
        DocumentSnapshot snapshot = await(reference(uid, provider).get(), "Failed to read provider connection.");
        if (!snapshot.exists() || snapshot.getData() == null) {
            return Optional.empty();
        }
        ProviderConnectionDocument document = toDocument(snapshot.getData());
        if (!uid.equals(document.uid())) {
            return Optional.empty();
        }
        return Optional.of(document);
    }

    @Override
    public void saveConnected(ProviderConnectionDocument connection) {
        Map<String, Object> data = connectedData(connection);
        DocumentReference reference = reference(connection.uid(), connection.provider());
        await(firestore.runTransaction(transaction -> {
            DocumentSnapshot existing = transaction.get(reference).get();
            if (!existing.exists()) {
                data.put("createdAt", timestamp(connection.createdAt()));
            }
            transaction.set(reference, data, SetOptions.merge());
            return null;
        }), "Failed to save provider connection.");
    }

    @Override
    public boolean saveConnectedIfNotSuperseded(ProviderConnectionDocument connection, Instant authorizationIssuedAt) {
        Map<String, Object> data = connectedData(connection);
        DocumentReference reference = reference(connection.uid(), connection.provider());
        return await(firestore.runTransaction(transaction -> {
            DocumentSnapshot existing = transaction.get(reference).get();
            if (existing.exists()) {
                if (!connection.uid().equals(existing.getString("uid"))) {
                    return false;
                }
                Instant connectedAt = toInstant(existing.get("connectedAt"));
                Instant disconnectedAt = toInstant(existing.get("disconnectedAt"));
                if (isAfter(connectedAt, authorizationIssuedAt) || isAfter(disconnectedAt, authorizationIssuedAt)) {
                    return false;
                }
            } else {
                data.put("createdAt", timestamp(connection.createdAt()));
            }
            transaction.set(reference, data, SetOptions.merge());
            return true;
        }), "Failed to save provider connection.");
    }

    private static boolean isAfter(Instant event, Instant issuedAt) {
        return event != null && issuedAt != null && event.isAfter(issuedAt);
    }

    private static Map<String, Object> connectedData(ProviderConnectionDocument connection) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("uid", connection.uid());
        data.put("provider", connection.provider());
        data.put("status", connection.status());
        data.put("statusReason", null);
        data.put("providerUserId", connection.providerUserId());
        data.put("legacyUserId", connection.legacyUserId());
        data.put("grantedScopes", connection.grantedScopes());
        data.put("encryptedRefreshToken", encrypted(connection.encryptedRefreshToken()));
        if (connection.encryptedSession() != null) {
            // Only session-based providers (Medtronic) write it, so Google Health documents keep their exact shape.
            data.put("encryptedSession", encrypted(connection.encryptedSession()));
        }
        data.put("connectedAt", timestamp(connection.connectedAt()));
        data.put("disconnectedAt", null);
        data.put("updatedAt", timestamp(connection.updatedAt()));
        return data;
    }

    @Override
    public boolean claimAccountLink(String provider, String providerUserId, String uid, Instant now) {
        DocumentReference link = firestore.collection(LINKS_COLLECTION_NAME).document(linkId(provider, providerUserId));
        return await(firestore.runTransaction(transaction -> {
            DocumentSnapshot snapshot = transaction.get(link).get();
            if (snapshot.exists()) {
                String linkedUid = snapshot.getString("uid");
                return uid.equals(linkedUid);
            }
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("uid", uid);
            data.put("provider", provider);
            data.put("providerUserId", providerUserId);
            data.put("createdAt", timestamp(now));
            transaction.set(link, data);
            return true;
        }), "Failed to link provider account.");
    }

    @Override
    public void releaseAccountLink(String provider, String providerUserId, String uid) {
        if (providerUserId == null || providerUserId.isBlank()) {
            return;
        }
        DocumentReference link = firestore.collection(LINKS_COLLECTION_NAME).document(linkId(provider, providerUserId));
        await(firestore.runTransaction(transaction -> {
            DocumentSnapshot snapshot = transaction.get(link).get();
            if (snapshot.exists() && uid.equals(snapshot.getString("uid"))) {
                transaction.delete(link);
            }
            return null;
        }), "Failed to release provider account link.");
    }

    @Override
    public void updateRefreshToken(String uid, String provider, EncryptedValue refreshToken, Instant now) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("encryptedRefreshToken", encrypted(refreshToken));
        data.put("updatedAt", timestamp(now));
        merge(uid, provider, data, "Failed to update provider token.");
    }

    @Override
    public boolean replaceEncryptedSession(
            String uid,
            String provider,
            EncryptedValue expected,
            EncryptedValue replacement,
            Instant now
    ) {
        DocumentReference reference = reference(uid, provider);
        return await(firestore.runTransaction(transaction -> {
            DocumentSnapshot snapshot = transaction.get(reference).get();
            if (!snapshot.exists() || !uid.equals(snapshot.getString("uid"))
                    || !ProviderConnectionDocument.STATUS_CONNECTED.equals(snapshot.getString("status"))
                    || !Objects.equals(expected, toEncrypted(snapshot.get("encryptedSession")))) {
                return false;
            }
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("encryptedSession", encrypted(replacement));
            data.put("updatedAt", timestamp(now));
            transaction.set(reference, data, SetOptions.merge());
            return true;
        }), "Failed to update provider session.");
    }

    @Override
    public boolean markNotConnectedIfSessionMatches(String uid, String provider, EncryptedValue expected,
            String status, String reason, Instant now) {
        DocumentReference reference = reference(uid, provider);
        return await(firestore.runTransaction(transaction -> {
            DocumentSnapshot snapshot = transaction.get(reference).get();
            if (!snapshot.exists() || !uid.equals(snapshot.getString("uid"))
                    || !ProviderConnectionDocument.STATUS_CONNECTED.equals(snapshot.getString("status"))
                    || !Objects.equals(expected, toEncrypted(snapshot.get("encryptedSession")))) {
                return false;
            }
            transaction.set(reference, notConnectedData(uid, provider, status, reason, now), SetOptions.merge());
            return true;
        }), "Failed to update provider connection status.");
    }

    @Override
    public void markNotConnected(String uid, String provider, String status, String reason, Instant now) {
        merge(uid, provider, notConnectedData(uid, provider, status, reason, now),
                "Failed to update provider connection status.");
    }

    private static Map<String, Object> notConnectedData(String uid, String provider, String status, String reason,
            Instant now) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("uid", uid);
        data.put("provider", provider);
        data.put("status", status);
        data.put("statusReason", reason);
        data.put("encryptedRefreshToken", FieldValue.delete());
        // Deleting an absent field is a no-op, so this is harmless for refresh-token providers.
        data.put("encryptedSession", FieldValue.delete());
        data.put("syncLease", FieldValue.delete());
        if (ProviderConnectionDocument.STATUS_DISCONNECTED.equals(status)) {
            data.put("disconnectedAt", timestamp(now));
        }
        data.put("updatedAt", timestamp(now));
        return data;
    }

    @Override
    public void updateMetricState(String uid, String provider, String metricKey, MetricSyncState state, Instant now) {
        Map<String, Object> metric = new LinkedHashMap<>();
        metric.put("availability", state.availability());
        metric.put("sourceFamily", state.sourceFamily());
        metric.put("syncedThrough", timestamp(state.syncedThrough()));
        metric.put("lastAttemptAt", timestamp(state.lastAttemptAt()));
        metric.put("lastSuccessAt", timestamp(state.lastSuccessAt()));
        metric.put("lastError", state.lastError());
        metric.put("lastPointCount", state.lastPointCount());
        metric.put("reconciledThrough", timestamp(state.reconciledThrough()));
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("metrics", Map.of(metricKey, metric));
        data.put("updatedAt", timestamp(now));
        merge(uid, provider, data, "Failed to update metric sync state.");
    }

    @Override
    public void clearMetricStates(String uid, String provider, Instant now) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("metrics", FieldValue.delete());
        data.put("updatedAt", timestamp(now));
        merge(uid, provider, data, "Failed to reset metric sync state.");
    }

    @Override
    public void updateSyncSummary(
            String uid,
            String provider,
            Instant lastSyncAt,
            String lastSyncResult,
            List<PairedWearable> pairedWearables,
            Instant now
    ) {
        Map<String, Object> data = new LinkedHashMap<>();
        if (lastSyncAt != null) {
            data.put("lastSyncAt", timestamp(lastSyncAt));
        }
        data.put("lastSyncResult", lastSyncResult);
        if (pairedWearables != null) {
            List<Map<String, Object>> wearables = new ArrayList<>();
            for (PairedWearable wearable : pairedWearables) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("displayName", wearable.displayName());
                item.put("deviceType", wearable.deviceType());
                item.put("batteryLevel", wearable.batteryLevel());
                item.put("lastSyncTime", timestamp(wearable.lastSyncTime()));
                wearables.add(item);
            }
            data.put("pairedWearables", wearables);
        }
        data.put("updatedAt", timestamp(now));
        merge(uid, provider, data, "Failed to update sync summary.");
    }

    @Override
    public void updateDataDeletion(String uid, String provider, DataDeletionState state, Instant now) {
        Map<String, Object> deletion = new LinkedHashMap<>();
        deletion.put("status", state.status());
        deletion.put("requestedAt", timestamp(state.requestedAt()));
        deletion.put("completedAt", timestamp(state.completedAt()));
        deletion.put("deletedDocuments", state.deletedDocuments());
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("uid", uid);
        data.put("provider", provider);
        data.put("dataDeletion", deletion);
        data.put("updatedAt", timestamp(now));
        merge(uid, provider, data, "Failed to update data deletion state.");
    }

    @Override
    public boolean acquireLease(String uid, String provider, String owner, Instant now, Instant expiresAt) {
        DocumentReference reference = reference(uid, provider);
        return await(firestore.runTransaction(transaction -> {
            DocumentSnapshot snapshot = transaction.get(reference).get();
            Map<String, Object> lease = snapshot.exists() ? toMap(snapshot.get("syncLease")) : Map.of();
            Instant leaseExpiresAt = toInstant(lease.get("expiresAt"));
            String leaseOwner = toStringValue(lease.get("owner"));
            if (leaseExpiresAt != null && leaseExpiresAt.isAfter(now) && !Objects.equals(owner, leaseOwner)) {
                return false;
            }
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("uid", uid);
            data.put("provider", provider);
            data.put("syncLease", Map.of("owner", owner, "expiresAt", timestamp(expiresAt)));
            transaction.set(reference, data, SetOptions.merge());
            return true;
        }), "Failed to acquire sync lease.");
    }

    @Override
    public void releaseLease(String uid, String provider, String owner) {
        DocumentReference reference = reference(uid, provider);
        await(firestore.runTransaction(transaction -> {
            DocumentSnapshot snapshot = transaction.get(reference).get();
            if (!snapshot.exists()) {
                return null;
            }
            Map<String, Object> lease = toMap(snapshot.get("syncLease"));
            if (Objects.equals(owner, toStringValue(lease.get("owner")))) {
                transaction.set(reference, Map.of("syncLease", FieldValue.delete()), SetOptions.merge());
            }
            return null;
        }), "Failed to release sync lease.");
    }

    private void merge(String uid, String provider, Map<String, Object> data, String failureMessage) {
        await(reference(uid, provider).set(data, SetOptions.merge()), failureMessage);
    }

    private DocumentReference reference(String uid, String provider) {
        return firestore.collection(COLLECTION_NAME).document(documentId(uid, provider));
    }

    private ProviderConnectionDocument toDocument(Map<String, Object> data) {
        Map<String, MetricSyncState> metrics = new LinkedHashMap<>();
        toMap(data.get("metrics")).forEach((key, value) -> {
            Map<String, Object> metric = toMap(value);
            metrics.put(key, new MetricSyncState(
                    toStringValue(metric.get("availability")),
                    toStringValue(metric.get("sourceFamily")),
                    toInstant(metric.get("syncedThrough")),
                    toInstant(metric.get("lastAttemptAt")),
                    toInstant(metric.get("lastSuccessAt")),
                    toStringValue(metric.get("lastError")),
                    toLong(metric.get("lastPointCount")),
                    toInstant(metric.get("reconciledThrough"))));
        });
        List<PairedWearable> wearables = new ArrayList<>();
        Object rawWearables = data.get("pairedWearables");
        if (rawWearables instanceof List<?> list) {
            for (Object item : list) {
                Map<String, Object> wearable = toMap(item);
                wearables.add(new PairedWearable(
                        toStringValue(wearable.get("displayName")),
                        toStringValue(wearable.get("deviceType")),
                        toInteger(wearable.get("batteryLevel")),
                        toInstant(wearable.get("lastSyncTime"))));
            }
        }
        Map<String, Object> deletion = toMap(data.get("dataDeletion"));
        DataDeletionState dataDeletion = deletion.isEmpty() ? null : new DataDeletionState(
                toStringValue(deletion.get("status")),
                toInstant(deletion.get("requestedAt")),
                toInstant(deletion.get("completedAt")),
                toLong(deletion.get("deletedDocuments")));
        return new ProviderConnectionDocument(
                toStringValue(data.get("uid")),
                toStringValue(data.get("provider")),
                toStringValue(data.get("status")),
                toStringValue(data.get("providerUserId")),
                toStringValue(data.get("legacyUserId")),
                toStringList(data.get("grantedScopes")),
                toEncrypted(data.get("encryptedRefreshToken")),
                wearables,
                metrics,
                toInstant(data.get("lastSyncAt")),
                toStringValue(data.get("lastSyncResult")),
                toStringValue(data.get("statusReason")),
                dataDeletion,
                toInstant(data.get("connectedAt")),
                toInstant(data.get("disconnectedAt")),
                toInstant(data.get("createdAt")),
                toInstant(data.get("updatedAt")),
                toEncrypted(data.get("encryptedSession")));
    }
}
