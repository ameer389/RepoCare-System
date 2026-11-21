package com.repocare.backend.config;

import com.google.auth.oauth2.GoogleCredentials;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.springframework.util.StringUtils;

/**
 * Loads Firebase Admin / Google Cloud credentials.
 *
 * <p>When {@code repocare.firebase.credentials-path} is set, credentials are read from that file. Otherwise the
 * existing Application Default Credentials lookup ({@code GOOGLE_APPLICATION_CREDENTIALS}, gcloud, metadata server)
 * is used unchanged. Error messages never include the file path or its content, and nothing here logs either.
 */
public final class FirebaseCredentialsLoader {

    private static final List<String> CLOUD_PLATFORM_SCOPE = List.of("https://www.googleapis.com/auth/cloud-platform");

    private FirebaseCredentialsLoader() {
    }

    /** Lookup used when no credentials file is configured; a seam so tests can observe the ADC branch. */
    @FunctionalInterface
    interface ApplicationDefault {
        GoogleCredentials get() throws IOException;
    }

    public static GoogleCredentials load(String credentialsPath) throws IOException {
        return load(credentialsPath, GoogleCredentials::getApplicationDefault);
    }

    static GoogleCredentials load(String credentialsPath, ApplicationDefault applicationDefault)
            throws IOException {
        if (!StringUtils.hasText(credentialsPath)) {
            return applicationDefault.get();
        }
        Path path = Path.of(credentialsPath.trim());
        if (!Files.isRegularFile(path)) {
            throw new IllegalStateException(
                    "Firebase Admin credentials file set by REPOCARE_FIREBASE_CREDENTIALS_PATH does not exist or is not a file.");
        }
        try (InputStream stream = Files.newInputStream(path)) {
            return GoogleCredentials.fromStream(stream).createScoped(CLOUD_PLATFORM_SCOPE);
        } catch (IOException | RuntimeException exception) {
            // The cause is deliberately dropped: parser and I/O messages can echo the path or file content.
            throw new IllegalStateException(
                    "Firebase Admin credentials file set by REPOCARE_FIREBASE_CREDENTIALS_PATH could not be read or parsed ("
                            + exception.getClass().getSimpleName() + ").");
        }
    }
}
