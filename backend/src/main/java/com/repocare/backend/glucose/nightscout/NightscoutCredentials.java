package com.repocare.backend.glucose.nightscout;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.repocare.backend.firebase.document.EncryptedValue;
import com.repocare.backend.glucose.nightscout.NightscoutException.Kind;
import com.repocare.backend.sensor.googlehealth.GoogleHealthTokenCipher;
import com.repocare.backend.sensor.googlehealth.GoogleHealthTokenKeyUnavailableException;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Seals and opens a user's Nightscout credentials (site host + access key) as one AES-256-GCM value stored in
 * {@code providerConnections.encryptedSession}. The associated data binds the value to the user, so a sealed value
 * copied to another user's record cannot be opened. Uses the existing provider-secret cipher with Nightscout's own
 * key set ({@code REPOCARE_NIGHTSCOUT_TOKEN_KEYS}).
 */
public class NightscoutCredentials {

    public record Opened(NightscoutSite site, String accessKey) {

        @Override
        public String toString() {
            return "Opened[site=" + site.host() + ", accessKey=<redacted>]";
        }
    }

    private final GoogleHealthTokenCipher cipher;
    private final ObjectMapper json;

    public NightscoutCredentials(GoogleHealthTokenCipher cipher, ObjectMapper json) {
        this.cipher = cipher;
        this.json = json;
    }

    public EncryptedValue seal(String uid, NightscoutSite site, String accessKey) {
        Map<String, String> plain = new LinkedHashMap<>();
        plain.put("host", site.host());
        plain.put("accessKey", accessKey);
        try {
            return cipher.encrypt(json.writeValueAsString(plain), associatedData(uid));
        } catch (JsonProcessingException impossible) {
            throw new IllegalStateException("Unable to seal Nightscout credentials.");
        }
    }

    /**
     * @throws NightscoutException {@link Kind#TEMPORARILY_UNAVAILABLE} when the value cannot be decrypted with the
     *         configured keys (the stored value is kept; it works again once the key is restored)
     */
    public Opened open(String uid, EncryptedValue sealed) {
        String plain;
        try {
            plain = cipher.decrypt(sealed, associatedData(uid));
        } catch (GoogleHealthTokenKeyUnavailableException unavailable) {
            throw new NightscoutException(Kind.TEMPORARILY_UNAVAILABLE);
        }
        try {
            JsonNode node = json.readTree(plain);
            String host = node.path("host").asText("");
            String accessKey = node.path("accessKey").asText("");
            return new Opened(new NightscoutSite(host), accessKey);
        } catch (JsonProcessingException corrupt) {
            throw new NightscoutException(Kind.TEMPORARILY_UNAVAILABLE);
        }
    }

    private static String associatedData(String uid) {
        return "nightscout|session|" + uid;
    }
}
