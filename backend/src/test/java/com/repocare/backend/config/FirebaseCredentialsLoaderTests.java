package com.repocare.backend.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.google.auth.oauth2.AccessToken;
import com.google.auth.oauth2.GoogleCredentials;
import com.google.auth.oauth2.ServiceAccountCredentials;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateCrtKey;
import java.util.Base64;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FirebaseCredentialsLoaderTests {

    private static final String CLIENT_EMAIL = "loader-test@loader-test-project.iam.gserviceaccount.com";

    @TempDir
    Path tempDir;

    @Test
    void blankPathUsesApplicationDefaultCredentials() throws Exception {
        GoogleCredentials applicationDefault = GoogleCredentials.create(new AccessToken("marker", null));
        AtomicInteger calls = new AtomicInteger();

        assertThat(FirebaseCredentialsLoader.load("   ", () -> {
            calls.incrementAndGet();
            return applicationDefault;
        })).isSameAs(applicationDefault);
        assertThat(FirebaseCredentialsLoader.load(null, () -> applicationDefault)).isSameAs(applicationDefault);
        assertThat(calls).hasValue(1);
        assertThat(FirebaseCredentialsLoader.load("", () -> {
            calls.incrementAndGet();
            return applicationDefault;
        })).isSameAs(applicationDefault);
        assertThat(calls).hasValue(2);
    }

    @Test
    void configuredFileLoadsServiceAccountAndDoesNotUseApplicationDefault() throws Exception {
        Path credentials = tempDir.resolve("service-account.json");
        Files.writeString(credentials, serviceAccountJson(), StandardCharsets.UTF_8);
        AtomicInteger calls = new AtomicInteger();

        GoogleCredentials loaded = FirebaseCredentialsLoader.load(credentials.toString(), () -> {
            calls.incrementAndGet();
            return GoogleCredentials.create(new AccessToken("unused", null));
        });

        assertThat(loaded).isInstanceOf(ServiceAccountCredentials.class);
        assertThat(((ServiceAccountCredentials) loaded).getClientEmail()).isEqualTo(CLIENT_EMAIL);
        assertThat(calls).hasValue(0);
    }

    @Test
    void missingFileFailsWithoutEchoingThePath() {
        Path missing = tempDir.resolve("does-not-exist-secret-name.json");

        assertThatThrownBy(() -> FirebaseCredentialsLoader.load(missing.toString()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("REPOCARE_FIREBASE_CREDENTIALS_PATH")
                .hasMessageNotContaining("does-not-exist-secret-name")
                .hasMessageNotContaining(tempDir.toString());
    }

    @Test
    void unreadableContentFailsWithoutEchoingContentOrPath() throws Exception {
        Path broken = tempDir.resolve("broken-credentials.json");
        Files.writeString(broken, "{\"private_key\":\"LEAKED-SECRET-MARKER\"", StandardCharsets.UTF_8);

        assertThatThrownBy(() -> FirebaseCredentialsLoader.load(broken.toString()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("could not be read or parsed")
                .hasMessageNotContaining("LEAKED-SECRET-MARKER")
                .hasMessageNotContaining("broken-credentials")
                .hasNoCause();
    }

    private static String serviceAccountJson() throws Exception {
        // Generated per test run so no real key material is ever stored in the repository.
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        RSAPrivateCrtKey key = (RSAPrivateCrtKey) generator.generateKeyPair().getPrivate();
        String base64 = Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.US_ASCII))
                .encodeToString(key.getEncoded());
        String pem = "-----BEGIN PRIVATE KEY-----\n" + base64 + "\n-----END PRIVATE KEY-----\n";
        return """
                {
                  "type": "service_account",
                  "project_id": "loader-test-project",
                  "private_key_id": "loader-test-key-id",
                  "private_key": "%s",
                  "client_email": "%s",
                  "client_id": "1234567890",
                  "token_uri": "https://oauth2.googleapis.com/token"
                }
                """.formatted(pem.replace("\n", "\\n"), CLIENT_EMAIL);
    }
}
