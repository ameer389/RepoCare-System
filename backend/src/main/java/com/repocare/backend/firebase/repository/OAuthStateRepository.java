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
}
