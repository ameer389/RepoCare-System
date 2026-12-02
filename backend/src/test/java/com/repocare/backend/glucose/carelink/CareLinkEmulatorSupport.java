package com.repocare.backend.glucose.carelink;

import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.FirestoreOptions;
import com.google.cloud.firestore.QueryDocumentSnapshot;
import com.repocare.backend.firebase.repository.FirestoreGlucoseRecordRepository;
import com.repocare.backend.firebase.repository.FirestoreGlucoseSourceRepository;
import com.repocare.backend.glucose.history.GlucoseHistoryService;
import com.repocare.backend.glucose.ingest.CrossSourceReconciler;
import com.repocare.backend.glucose.ingest.GlucoseIngestionService;
import com.repocare.backend.glucose.normalize.GlucoseNormalizer;
import com.repocare.backend.glucose.normalize.GlucoseValidationProperties;
import com.repocare.backend.glucose.normalize.TreatmentNormalizer;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Wiring for CareLink emulator tests: the real Firestore repositories against the LOCAL emulator only (a
 * {@code demo-} project can never reach a real Firebase project), and removal of everything a test user wrote.
 */
final class CareLinkEmulatorSupport {

    static final List<String> COLLECTIONS = List.of("glucoseReadings", "glucoseTreatments", "glucoseSources");

    final Firestore firestore;
    final FirestoreGlucoseRecordRepository records;
    final FirestoreGlucoseSourceRepository sources;
    final GlucoseIngestionService ingestion;
    final CareLinkCsvImportService importer;
    final GlucoseHistoryService history;

    CareLinkEmulatorSupport() throws Exception {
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
        records = new FirestoreGlucoseRecordRepository(firestore, Duration.ofSeconds(30));
        sources = new FirestoreGlucoseSourceRepository(firestore, Duration.ofSeconds(30));
        ingestion = new GlucoseIngestionService(new GlucoseNormalizer(GlucoseValidationProperties.defaults()),
                new TreatmentNormalizer(GlucoseValidationProperties.defaults()), records, sources,
                Clock.systemUTC());
        importer = new CareLinkCsvImportService(CareLinkCsvProperties.defaults(), ingestion, records, sources,
                Clock.systemUTC());
        history = new GlucoseHistoryService(records, sources,
                new CrossSourceReconciler(CrossSourceReconciler.Policy.DEFAULT), Clock.systemUTC());
    }

    /** Deletes every glucose document of {@code uid}; returns how many were deleted. */
    int deleteAll(String uid) throws Exception {
        int deleted = 0;
        for (String collection : COLLECTIONS) {
            for (QueryDocumentSnapshot document : firestore.collection(collection).whereEqualTo("uid", uid).get()
                    .get(60, TimeUnit.SECONDS).getDocuments()) {
                document.getReference().delete().get(30, TimeUnit.SECONDS);
                deleted++;
            }
        }
        return deleted;
    }

    int remaining(String uid) throws Exception {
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
