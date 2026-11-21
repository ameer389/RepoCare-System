package com.repocare.backend.config;

import com.google.cloud.firestore.Firestore;
import com.google.cloud.storage.Bucket;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.cloud.FirestoreClient;
import com.google.firebase.cloud.StorageClient;
import java.io.IOException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.util.StringUtils;

@Configuration
@Profile("!test")
public class FirebaseAdminConfig {

    @Bean
    FirebaseApp firebaseApp(
            @Value("${repocare.firebase.storage-bucket:}") String storageBucket,
            @Value("${repocare.firebase.credentials-path:}") String credentialsPath
    ) {
        try {
            return FirebaseApp.getInstance();
        } catch (IllegalStateException exception) {
            return initializeDefaultFirebaseApp(storageBucket, credentialsPath);
        }
    }

    private FirebaseApp initializeDefaultFirebaseApp(String storageBucket, String credentialsPath) {
        try {
            FirebaseOptions.Builder optionsBuilder = FirebaseOptions.builder()
                    .setCredentials(FirebaseCredentialsLoader.load(credentialsPath));
            if (StringUtils.hasText(storageBucket)) {
                optionsBuilder.setStorageBucket(storageBucket);
            }
            FirebaseOptions options = optionsBuilder.build();

            return FirebaseApp.initializeApp(options);
        } catch (IOException exception) {
            throw new IllegalStateException(
                    "Firebase Admin credentials could not be loaded. Set GOOGLE_APPLICATION_CREDENTIALS or REPOCARE_FIREBASE_CREDENTIALS_PATH outside the repository.",
                    exception);
        }
    }

    @Bean
    FirebaseAuth firebaseAuth(FirebaseApp firebaseApp) {
        return FirebaseAuth.getInstance(firebaseApp);
    }

    @Bean
    FirebaseMessaging firebaseMessaging(FirebaseApp firebaseApp) {
        return FirebaseMessaging.getInstance(firebaseApp);
    }

    @Bean
    Firestore firestore(FirebaseApp firebaseApp) {
        return FirestoreClient.getFirestore(firebaseApp);
    }

    @Bean
    Bucket firebaseStorageBucket(
            FirebaseApp firebaseApp,
            @Value("${repocare.firebase.storage-bucket:}") String storageBucket
    ) {
        StorageClient storageClient = StorageClient.getInstance(firebaseApp);
        if (StringUtils.hasText(storageBucket)) {
            return storageClient.bucket(storageBucket);
        }
        return storageClient.bucket();
    }
}
