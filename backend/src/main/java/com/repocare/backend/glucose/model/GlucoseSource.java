package com.repocare.backend.glucose.model;

import java.util.Objects;
import java.util.regex.Pattern;

/**
 * One data source of one user: a provider plus a connection id (for example one Nightscout site, or the user's
 * CareLink CSV imports). The id becomes part of Firestore document IDs, so it is restricted to a safe alphabet.
 */
public record GlucoseSource(GlucoseProvider provider, String connectionId) {

    private static final Pattern CONNECTION_ID = Pattern.compile("[A-Za-z0-9-]{1,40}");

    public GlucoseSource {
        Objects.requireNonNull(provider, "provider");
        if (connectionId == null || !CONNECTION_ID.matcher(connectionId).matches()) {
            throw new IllegalArgumentException("connectionId must be 1-40 letters, digits or hyphens.");
        }
    }

    /** {@code PROVIDER_connectionId}, used inside document IDs. */
    public String key() {
        return provider.name() + "_" + connectionId;
    }
}
