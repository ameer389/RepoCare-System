package com.repocare.backend.glucose.analytics;

import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.FirestoreOptions;
import com.google.cloud.firestore.QueryDocumentSnapshot;
import com.repocare.backend.firebase.repository.FirestoreGlucoseRecordRepository;
import com.repocare.backend.firebase.repository.FirestoreGlucoseSourceRepository;
import com.repocare.backend.glucose.carelink.CareLinkCsvImportService;
import com.repocare.backend.glucose.carelink.CareLinkCsvProperties;
import com.repocare.backend.glucose.ingest.GlucoseIngestionService;
import com.repocare.backend.glucose.normalize.GlucoseNormalizer;
import com.repocare.backend.glucose.normalize.GlucoseValidationProperties;
import com.repocare.backend.glucose.normalize.TreatmentNormalizer;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Analytics over the real Firestore repositories against the LOCAL emulator only (a {@code demo-} project can never
 * reach a real Firebase project), plus removal of everything a test user wrote.
 */
final class AnalyticsEmulatorSupport {

    static final List<String> COLLECTIONS = List.of("glucoseReadings", "glucoseTreatments", "glucoseSources");

    final Firestore firestore;
    final GlucoseIngestionService ingestion;
    final CareLinkCsvImportService importer;
    final GlucoseAnalyticsService analytics;

    AnalyticsEmulatorSupport(Clock clock) throws Exception {
        String project = System.getenv().getOrDefault("GLUCOSE_EMULATOR_PROJECT", "demo-repocare-glucose");
        if (!project.startsWith("demo-")) {
            throw new IllegalStateException("Emulator tests only run against a demo- project.");
        }
        firestore = FirestoreOptions.newBuilder()
                .setProjectId(project)
                .setEmulatorHost(System.getenv("FIRESTORE_EMULATOR_HOST"))
                .setCredentials(new FirestoreOptions.EmulatorCredentials())
                .build()
                .getService();
        firestore.collection("glucoseProbe").document("probe").get().get(30, TimeUnit.SECONDS);
        FirestoreGlucoseRecordRepository records = new FirestoreGlucoseRecordRepository(firestore,
                Duration.ofSeconds(30));
        FirestoreGlucoseSourceRepository sources = new FirestoreGlucoseSourceRepository(firestore,
                Duration.ofSeconds(30));
        ingestion = new GlucoseIngestionService(new GlucoseNormalizer(GlucoseValidationProperties.defaults()),
                new TreatmentNormalizer(GlucoseValidationProperties.defaults()), records, sources, clock);
        importer = new CareLinkCsvImportService(CareLinkCsvProperties.defaults(), ingestion, records, sources, clock);
        analytics = new GlucoseAnalyticsService(records, sources, AnalyticsPolicy.DEFAULT, clock);
    }

    /** Deletes every glucose document of {@code uid}; returns how many remain (0 expected). */
    int deleteAll(String uid) throws Exception {
        for (String collection : COLLECTIONS) {
            for (QueryDocumentSnapshot document : firestore.collection(collection).whereEqualTo("uid", uid).get()
                    .get(60, TimeUnit.SECONDS).getDocuments()) {
                document.getReference().delete().get(30, TimeUnit.SECONDS);
            }
        }
        int remaining = 0;
        for (String collection : COLLECTIONS) {
            remaining += firestore.collection(collection).whereEqualTo("uid", uid).get().get(60, TimeUnit.SECONDS)
                    .size();
        }
        return remaining;
    }

    void close() throws Exception {
        firestore.close();
    }
}
