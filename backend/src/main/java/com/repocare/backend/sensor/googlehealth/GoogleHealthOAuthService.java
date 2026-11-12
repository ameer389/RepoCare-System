package com.repocare.backend.sensor.googlehealth;

import com.repocare.backend.firebase.document.EncryptedValue;
import com.repocare.backend.firebase.document.OAuthStateDocument;
import com.repocare.backend.firebase.document.ProviderConnectionDocument;
import com.repocare.backend.firebase.repository.OAuthStateRepository;
import com.repocare.backend.firebase.repository.ProviderConnectionRepository;
import com.repocare.backend.sensor.googlehealth.dto.ConnectGoogleHealthResponse;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * Backend-only OAuth for Google Health: creates single-use authorization requests and completes the callback.
 * Tokens and authorization codes never leave the backend and are never logged.
 */
public class GoogleHealthOAuthService {

    private static final Logger LOGGER = LoggerFactory.getLogger(GoogleHealthOAuthService.class);
    static final String PROVIDER = GoogleHealthScopes.PROVIDER;

    private final GoogleHealthProperties properties;
    private final GoogleHealthOAuthClient oauthClient;
    private final GoogleHealthApiClient apiClient;
    private final GoogleHealthTokenCipher cipher;
    private final OAuthStateRepository stateRepository;
    private final ProviderConnectionRepository connectionRepository;
    private final SecureRandom random;
    private final Clock clock;

    public GoogleHealthOAuthService(
            GoogleHealthProperties properties,
            GoogleHealthOAuthClient oauthClient,
            GoogleHealthApiClient apiClient,
            GoogleHealthTokenCipher cipher,
            OAuthStateRepository stateRepository,
            ProviderConnectionRepository connectionRepository,
            SecureRandom random,
            Clock clock
    ) {
        this.properties = properties;
        this.oauthClient = oauthClient;
        this.apiClient = apiClient;
        this.cipher = cipher;
        this.stateRepository = stateRepository;
        this.connectionRepository = connectionRepository;
        this.random = random;
        this.clock = clock;
    }

    public ConnectGoogleHealthResponse startAuthorization(String uid) {
        Optional<ProviderConnectionDocument> existing = connectionRepository.find(uid, PROVIDER);
        if (existing.isPresent() && existing.get().isConnected()) {
            throw new GoogleHealthConflictException("Google Health is already connected.");
        }
        Instant now = clock.instant();
        Instant expiresAt = now.plus(properties.stateTtl());
        String state = randomUrlSafe(32);
        String codeVerifier = properties.pkceEnabled() ? randomUrlSafe(48) : null;
        EncryptedValue encryptedVerifier = codeVerifier == null
                ? null
                : cipher.encrypt(codeVerifier, verifierAssociatedData(uid));
        stateRepository.save(new OAuthStateDocument(sha256Hex(state), uid, PROVIDER, encryptedVerifier, now, expiresAt));

        UriComponentsBuilder url = UriComponentsBuilder.fromUriString(properties.authorizationUri())
                .queryParam("client_id", properties.clientId())
                .queryParam("redirect_uri", properties.redirectUri())
                .queryParam("response_type", "code")
                .queryParam("scope", String.join(" ", GoogleHealthScopes.REQUESTED))
                .queryParam("access_type", "offline")
                .queryParam("include_granted_scopes", "true")
                .queryParam("prompt", "consent")
                .queryParam("state", state);
        if (codeVerifier != null) {
            url.queryParam("code_challenge", s256(codeVerifier)).queryParam("code_challenge_method", "S256");
        }
        return new ConnectGoogleHealthResponse(url.encode().build().toUriString(), expiresAt);
    }

    /**
     * Completes the OAuth redirect and returns where to send the browser: the app return link with a result code.
     * Never throws; every failure maps to a result code.
     */
    public URI completeAuthorization(String code, String state, String error) {
        if (state == null || state.isBlank()) {
            return appRedirect(CallbackResult.INVALID_STATE);
        }
        Optional<OAuthStateDocument> consumed;
        try {
            consumed = stateRepository.consume(sha256Hex(state), clock.instant());
        } catch (RuntimeException exception) {
            LOGGER.warn("Google Health callback could not read state: {}", exception.getClass().getSimpleName());
            return appRedirect(CallbackResult.ERROR);
        }
        if (consumed.isEmpty() || !PROVIDER.equals(consumed.get().provider())) {
            return appRedirect(CallbackResult.INVALID_STATE);
        }
        OAuthStateDocument authorization = consumed.get();
        if (error != null && !error.isBlank()) {
            return appRedirect("access_denied".equals(error) ? CallbackResult.DENIED : CallbackResult.ERROR);
        }
        if (code == null || code.isBlank()) {
            return appRedirect(CallbackResult.ERROR);
        }
        try {
            return appRedirect(connect(authorization, code));
        } catch (RuntimeException exception) {
            LOGGER.warn("Google Health connection failed for uid={}: {}", authorization.uid(),
                    exception instanceof GoogleHealthApiException api ? api.reason() : exception.getClass().getSimpleName());
            return appRedirect(CallbackResult.ERROR);
        }
    }

    private CallbackResult connect(OAuthStateDocument authorization, String code) {
        String uid = authorization.uid();
        String codeVerifier = authorization.encryptedCodeVerifier() == null
                ? null
                : cipher.decrypt(authorization.encryptedCodeVerifier(), verifierAssociatedData(uid));
        GoogleHealthOAuthClient.Tokens tokens = oauthClient.exchangeCode(code, codeVerifier);

        List<String> grantedScopes = GoogleHealthScopes.grantedFrom(tokens.scope());
        if (tokens.refreshToken() == null || grantedScopes.isEmpty()) {
            revokeQuietly(tokens.refreshToken() != null ? tokens.refreshToken() : tokens.accessToken());
            return grantedScopes.isEmpty() ? CallbackResult.INSUFFICIENT_SCOPE : CallbackResult.ERROR;
        }

        GoogleHealthApiClient.Identity identity;
        try {
            identity = apiClient.identity(tokens.accessToken());
        } catch (GoogleHealthApiException exception) {
            revokeQuietly(tokens.refreshToken());
            return exception.isAccountNotLinked() ? CallbackResult.ACCOUNT_NOT_LINKED : CallbackResult.ERROR;
        }

        Instant now = clock.instant();
        Optional<ProviderConnectionDocument> existing = connectionRepository.find(uid, PROVIDER);
        if (existing.isPresent() && existing.get().providerUserId() != null
                && !existing.get().providerUserId().equals(identity.healthUserId())) {
            // A different Google account than before: release the old link before claiming the new one.
            connectionRepository.releaseAccountLink(PROVIDER, existing.get().providerUserId(), uid);
        }
        if (!connectionRepository.claimAccountLink(PROVIDER, identity.healthUserId(), uid, now)) {
            // Do NOT revoke here: Google revocation removes the whole grant of this Google account to the project,
            // which would silently break the other RepoCare user's working connection. The new tokens are simply
            // discarded (never stored).
            return CallbackResult.ALREADY_LINKED;
        }

        connectionRepository.saveConnected(new ProviderConnectionDocument(
                uid,
                PROVIDER,
                ProviderConnectionDocument.STATUS_CONNECTED,
                identity.healthUserId(),
                identity.legacyUserId(),
                grantedScopes,
                cipher.encrypt(tokens.refreshToken(), refreshTokenAssociatedData(uid)),
                null,
                null,
                null,
                null,
                null,
                null,
                now,
                null,
                now,
                now));
        LOGGER.info("Google Health connected for uid={} scopes={}", uid, grantedScopes.size());
        return CallbackResult.CONNECTED;
    }

    private void revokeQuietly(String token) {
        if (token == null) {
            return;
        }
        try {
            oauthClient.revoke(token);
        } catch (RuntimeException exception) {
            LOGGER.warn("Google Health token revocation failed: {}", exception.getClass().getSimpleName());
        }
    }

    URI appRedirect(CallbackResult result) {
        return UriComponentsBuilder.fromUriString(properties.appRedirectUri())
                .queryParam("result", result.code())
                .build()
                .toUri();
    }

    static String refreshTokenAssociatedData(String uid) {
        return uid + ":" + PROVIDER + ":refresh-token";
    }

    private static String verifierAssociatedData(String uid) {
        return uid + ":" + PROVIDER + ":pkce";
    }

    private String randomUrlSafe(int bytes) {
        byte[] buffer = new byte[bytes];
        random.nextBytes(buffer);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(buffer);
    }

    static String sha256Hex(String value) {
        return HexFormat.of().formatHex(sha256(value));
    }

    private static String s256(String verifier) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(sha256(verifier));
    }

    private static byte[] sha256(String value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.US_ASCII));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available.", exception);
        }
    }

    public enum CallbackResult {
        CONNECTED("connected"),
        DENIED("denied"),
        ACCOUNT_NOT_LINKED("account_not_linked"),
        ALREADY_LINKED("already_linked"),
        INSUFFICIENT_SCOPE("insufficient_scope"),
        INVALID_STATE("invalid_state"),
        ERROR("error");

        private final String code;

        CallbackResult(String code) {
            this.code = code;
        }

        public String code() {
            return code;
        }
    }
}
