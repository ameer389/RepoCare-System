package com.repocare.backend.sensor.medtronic.bridge;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * The COMPLETE CareLink OAuth session, exactly as the bridge returns it. Every field is needed to refresh, so it is
 * always stored (sealed) as a whole. Never logged: {@link #toString()} is redacted.
 *
 * <p>Absent optional fields are omitted on the way back to the bridge, whose strict schema rejects {@code null}.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record CareLinkSession(
        @JsonProperty("access_token") String accessToken,
        @JsonProperty("refresh_token") String refreshToken,
        @JsonProperty("client_id") String clientId,
        @JsonProperty("token_url") String tokenUrl,
        @JsonProperty("scope") String scope,
        @JsonProperty("audience") String audience
) {

    /**
     * True when every field required for a refresh is present. {@link JsonIgnore}: otherwise Jackson would emit a
     * {@code "complete"} property, which the bridge's strict session schema rejects.
     */
    @JsonIgnore
    public boolean isComplete() {
        return notBlank(accessToken) && notBlank(refreshToken) && notBlank(clientId) && notBlank(tokenUrl);
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }

    @Override
    public String toString() {
        return "CareLinkSession[redacted]";
    }
}
