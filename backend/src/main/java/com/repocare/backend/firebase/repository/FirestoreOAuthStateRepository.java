package com.repocare.backend.firebase.repository;

import static com.repocare.backend.firebase.repository.FirestoreDocumentMapper.toInstant;
import static com.repocare.backend.firebase.repository.FirestoreDocumentMapper.toStringValue;
import static com.repocare.backend.firebase.repository.FirestoreValues.await;
import static com.repocare.backend.firebase.repository.FirestoreValues.encrypted;
import static com.repocare.backend.firebase.repository.FirestoreValues.timestamp;
import static com.repocare.backend.firebase.repository.FirestoreValues.toEncrypted;

import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import com.repocare.backend.firebase.document.OAuthStateDocument;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Repository;

@Repository
public class FirestoreOAuthStateRepository implements OAuthStateRepository {

    static final String COLLECTION_NAME = "oauthStates";

    private final Firestore firestore;

    public FirestoreOAuthStateRepository(Firestore firestore) {
        this.firestore = firestore;
    }

    @Override
    public void save(OAuthStateDocument state) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("uid", state.uid());
        data.put("provider", state.provider());
        data.put("encryptedCodeVerifier", encrypted(state.encryptedCodeVerifier()));
        if (state.encryptedContext() != null) {
            // Only providers that need it write the field, so Google Health state documents are unchanged.
            data.put("encryptedContext", encrypted(state.encryptedContext()));
        }
        data.put("createdAt", timestamp(state.createdAt()));
        data.put("expiresAt", timestamp(state.expiresAt()));
        await(firestore.collection(COLLECTION_NAME).document(state.stateHash()).set(data),
                "Failed to save OAuth state.");
    }

    @Override
    public Optional<OAuthStateDocument> consume(String stateHash, Instant now) {
        DocumentReference reference = firestore.collection(COLLECTION_NAME).document(stateHash);
        return await(firestore.runTransaction(transaction -> {
            DocumentSnapshot snapshot = transaction.get(reference).get();
            if (!snapshot.exists()) {
                return Optional.<OAuthStateDocument>empty();
            }
            transaction.delete(reference);
            OAuthStateDocument state = toDocument(stateHash, snapshot.getData());
            if (state.expiresAt() == null || !state.expiresAt().isAfter(now)) {
                return Optional.<OAuthStateDocument>empty();
            }
            return Optional.of(state);
        }), "Failed to consume OAuth state.");
    }

    @Override
    public Optional<OAuthStateDocument> consumeOwned(String stateHash, String uid, String provider, Instant now) {
        DocumentReference reference = firestore.collection(COLLECTION_NAME).document(stateHash);
        return await(firestore.runTransaction(transaction -> {
            DocumentSnapshot snapshot = transaction.get(reference).get();
            if (!snapshot.exists()) {
                return Optional.<OAuthStateDocument>empty();
            }
            OAuthStateDocument state = toDocument(stateHash, snapshot.getData());
            if (!uid.equals(state.uid()) || !provider.equals(state.provider())) {
                // Someone else's state: leave it intact so its owner can still complete.
                return Optional.<OAuthStateDocument>empty();
            }
            transaction.delete(reference);
            if (state.expiresAt() == null || !state.expiresAt().isAfter(now)) {
                return Optional.<OAuthStateDocument>empty();
            }
            return Optional.of(state);
        }), "Failed to consume OAuth state.");
    }

    private OAuthStateDocument toDocument(String stateHash, Map<String, Object> data) {
        Map<String, Object> values = data == null ? Map.of() : data;
        return new OAuthStateDocument(
                stateHash,
                toStringValue(values.get("uid")),
                toStringValue(values.get("provider")),
                toEncrypted(values.get("encryptedCodeVerifier")),
                toInstant(values.get("createdAt")),
                toInstant(values.get("expiresAt")),
                toEncrypted(values.get("encryptedContext")));
    }
}
