package com.repocare.backend.sensor.googlehealth;

import com.repocare.backend.firebase.document.OAuthStateDocument;
import com.repocare.backend.firebase.repository.OAuthStateRepository;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

class InMemoryOAuthStateRepository implements OAuthStateRepository {

    final Map<String, OAuthStateDocument> states = new HashMap<>();

    @Override
    public void save(OAuthStateDocument state) {
        states.put(state.stateHash(), state);
    }

    @Override
    public Optional<OAuthStateDocument> consume(String stateHash, Instant now) {
        OAuthStateDocument state = states.remove(stateHash);
        if (state == null || !state.expiresAt().isAfter(now)) {
            return Optional.empty();
        }
        return Optional.of(state);
    }

    @Override
    public Optional<OAuthStateDocument> consumeOwned(String stateHash, String uid, String provider, Instant now) {
        OAuthStateDocument state = states.get(stateHash);
        if (state == null || !uid.equals(state.uid()) || !provider.equals(state.provider())) {
            return Optional.empty();
        }
        return consume(stateHash, now);
    }
}
