package com.repocare.backend.sensor.googlehealth;

import com.repocare.backend.firebase.document.ProviderConnectionDocument;
import com.repocare.backend.firebase.document.ProviderConnectionDocument.DataDeletionState;
import com.repocare.backend.firebase.repository.ProviderConnectionRepository;
import com.repocare.backend.sensor.googlehealth.dto.GoogleHealthStatusResponse;
import com.repocare.backend.sensor.googlehealth.dto.GoogleHealthStatusResponse.DataDeletionResponse;
import com.repocare.backend.sensor.googlehealth.dto.GoogleHealthStatusResponse.MetricStatusResponse;
import com.repocare.backend.sensor.googlehealth.dto.GoogleHealthStatusResponse.PairedWearableResponse;
import java.time.Clock;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Connection status, disconnect, and short-lived access tokens for synchronization.
 *
 * <p>Disconnect only stops access: the token is revoked and deleted, while stored health data stays until the user
 * separately asks for deletion (design G15).
 */
public class GoogleHealthConnectionService {

    private static final Logger LOGGER = LoggerFactory.getLogger(GoogleHealthConnectionService.class);
    static final String PROVIDER = GoogleHealthScopes.PROVIDER;
    public static final String STATUS_NOT_CONNECTED = "NOT_CONNECTED";
    private static final String SCOPE_PREFIX = "https://www.googleapis.com/auth/googlehealth.";

    private final ProviderConnectionRepository connectionRepository;
    private final GoogleHealthOAuthClient oauthClient;
    private final GoogleHealthTokenCipher cipher;
    private final Clock clock;

    public GoogleHealthConnectionService(
            ProviderConnectionRepository connectionRepository,
            GoogleHealthOAuthClient oauthClient,
            GoogleHealthTokenCipher cipher,
            Clock clock
    ) {
        this.connectionRepository = connectionRepository;
        this.oauthClient = oauthClient;
        this.cipher = cipher;
        this.clock = clock;
    }

    public GoogleHealthStatusResponse status(String uid) {
        return connectionRepository.find(uid, PROVIDER)
                .map(this::toStatus)
                .orElseGet(GoogleHealthConnectionService::notConnected);
    }

    public GoogleHealthStatusResponse disconnect(String uid) {
        Optional<ProviderConnectionDocument> existing = connectionRepository.find(uid, PROVIDER);
        if (existing.isEmpty()) {
            return notConnected();
        }
        ProviderConnectionDocument connection = existing.get();
        if (connection.encryptedRefreshToken() != null) {
            try {
                oauthClient.revoke(cipher.decrypt(connection.encryptedRefreshToken(),
                        GoogleHealthOAuthService.refreshTokenAssociatedData(uid)));
            } catch (RuntimeException exception) {
                // Local disconnect must still succeed; the token is deleted below either way.
                LOGGER.warn("Google Health revoke failed during disconnect for uid={}: {}", uid,
                        exception instanceof GoogleHealthApiException api ? api.reason() : exception.getClass().getSimpleName());
            }
        }
        connectionRepository.markNotConnected(uid, PROVIDER, ProviderConnectionDocument.STATUS_DISCONNECTED,
                "USER_DISCONNECTED", clock.instant());
        connectionRepository.releaseAccountLink(PROVIDER, connection.providerUserId(), uid);
        LOGGER.info("Google Health disconnected for uid={}", uid);
        return status(uid);
    }

    /**
     * Refreshes and returns an access token for {@code uid}. The access token is never persisted.
     *
     * <p>Only {@code invalid_grant} (revoked, expired, Testing-mode expiry) moves the connection to
     * {@code NEEDS_REAUTH}, which deletes the stored token. Any other token-endpoint failure, for example
     * {@code 401 invalid_client} after a wrong or rotated client secret, is a server-side problem: the token is kept
     * and the {@link GoogleHealthApiException} becomes {@code 502} (GH-1). A token that cannot be decrypted is a key
     * configuration problem: {@link GoogleHealthTokenKeyUnavailableException}, {@code 503}, token kept (GH-4).
     */
    public AccessGrant accessGrant(String uid) {
        ProviderConnectionDocument connection = connectionRepository.find(uid, PROVIDER)
                .filter(ProviderConnectionDocument::isConnected)
                .orElseThrow(() -> new GoogleHealthConflictException("Google Health is not connected.", "NOT_CONNECTED"));
        String associatedData = GoogleHealthOAuthService.refreshTokenAssociatedData(uid);
        String refreshToken = cipher.decrypt(connection.encryptedRefreshToken(), associatedData);
        GoogleHealthOAuthClient.Tokens tokens;
        try {
            tokens = oauthClient.refresh(refreshToken);
        } catch (GoogleHealthApiException exception) {
            if (exception.isInvalidGrant()) {
                markNeedsReauth(uid, "TOKEN_REVOKED_OR_EXPIRED");
                throw new GoogleHealthConflictException("Google Health needs to be reconnected.", "NEEDS_REAUTH");
            }
            // Status and error code are logged by GoogleHealthHttp and the controller; the token stays stored.
            throw exception;
        }
        String newRefreshToken = tokens.refreshToken() != null ? tokens.refreshToken() : refreshToken;
        if (tokens.refreshToken() != null || cipher.needsRotation(connection.encryptedRefreshToken())) {
            connectionRepository.updateRefreshToken(uid, PROVIDER, cipher.encrypt(newRefreshToken, associatedData),
                    clock.instant());
        }
        return new AccessGrant(tokens.accessToken(), connection);
    }

    public void markNeedsReauth(String uid, String reason) {
        connectionRepository.markNotConnected(uid, PROVIDER, ProviderConnectionDocument.STATUS_NEEDS_REAUTH, reason,
                clock.instant());
        LOGGER.info("Google Health needs reauthorization for uid={} reason={}", uid, reason);
    }

    /**
     * {@code UNSUPPORTED} written after a rejected filter (our request bug, fixed since) says nothing about the data:
     * report {@code UNKNOWN} until the next sync retries the metric and records a real availability.
     */
    static String reportedAvailability(ProviderConnectionDocument.MetricSyncState state) {
        if (GoogleHealthSyncService.AVAILABILITY_UNSUPPORTED.equals(state.availability())
                && GoogleHealthApiException.REASON_INVALID_FILTER.equals(state.lastError())) {
            return GoogleHealthSyncService.AVAILABILITY_UNKNOWN;
        }
        return state.availability();
    }

    private GoogleHealthStatusResponse toStatus(ProviderConnectionDocument connection) {
        List<MetricStatusResponse> metrics = connection.metrics().entrySet().stream()
                .sorted(java.util.Map.Entry.comparingByKey())
                .map(entry -> new MetricStatusResponse(
                        entry.getKey(),
                        reportedAvailability(entry.getValue()),
                        entry.getValue().syncedThrough(),
                        entry.getValue().lastSuccessAt()))
                .toList();
        List<PairedWearableResponse> wearables = connection.pairedWearables().stream()
                .sorted(Comparator.comparing(
                        ProviderConnectionDocument.PairedWearable::displayName,
                        Comparator.nullsLast(Comparator.naturalOrder())))
                .map(wearable -> new PairedWearableResponse(
                        wearable.displayName(), wearable.deviceType(), wearable.batteryLevel(), wearable.lastSyncTime()))
                .toList();
        DataDeletionState deletion = connection.dataDeletion();
        String status = connection.status() == null ? STATUS_NOT_CONNECTED : connection.status();
        if (ProviderConnectionDocument.STATUS_CONNECTED.equals(status) && connection.encryptedRefreshToken() == null) {
            status = ProviderConnectionDocument.STATUS_NEEDS_REAUTH;
        }
        return new GoogleHealthStatusResponse(
                status,
                connection.statusReason(),
                connection.connectedAt(),
                connection.lastSyncAt(),
                connection.lastSyncResult(),
                connection.grantedScopes().stream().map(GoogleHealthConnectionService::shortScope).toList(),
                wearables,
                metrics,
                deletion == null
                        ? new DataDeletionResponse("NONE", null, null, null)
                        : new DataDeletionResponse(deletion.status(), deletion.requestedAt(), deletion.completedAt(),
                        deletion.deletedDocuments()));
    }

    private static GoogleHealthStatusResponse notConnected() {
        return new GoogleHealthStatusResponse(STATUS_NOT_CONNECTED, null, null, null, null, List.of(), List.of(),
                List.of(), new DataDeletionResponse("NONE", null, null, null));
    }

    private static String shortScope(String scope) {
        return scope.startsWith(SCOPE_PREFIX) ? scope.substring(SCOPE_PREFIX.length()) : scope;
    }

    /** Access token plus the connection snapshot it was issued for. */
    public record AccessGrant(String accessToken, ProviderConnectionDocument connection) {

        @Override
        public String toString() {
            return "AccessGrant[redacted]";
        }
    }
}
