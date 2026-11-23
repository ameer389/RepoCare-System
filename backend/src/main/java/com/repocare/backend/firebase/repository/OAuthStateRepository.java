package com.repocare.backend.firebase.repository;

import com.repocare.backend.firebase.document.OAuthStateDocument;
import java.time.Instant;
import java.util.Optional;

public interface OAuthStateRepository {

    void save(OAuthStateDocument state);

    /**
     * Atomically reads and deletes the state. Returns it only if it existed and had not expired at {@code now},
     * so every state can be used at most once.
     */
    Optional<OAuthStateDocument> consume(String stateHash, Instant now);

    /**
     * Owner-scoped, atomic variant of {@link #consume}: the state is deleted and returned only if it belongs to
     * {@code uid} and {@code provider}. A state owned by anyone else is left untouched (not deleted), so a wrong-user
     * attempt can never burn another user's pending authorization. An owned state is deleted even when expired, and
     * returned only if unexpired at {@code now}, so it stays single-use.
     */
    Optional<OAuthStateDocument> consumeOwned(String stateHash, String uid, String provider, Instant now);
}
