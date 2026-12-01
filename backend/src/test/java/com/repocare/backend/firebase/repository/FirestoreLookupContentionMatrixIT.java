package com.repocare.backend.firebase.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.FirestoreOptions;
import com.google.cloud.firestore.Query;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/**
 * DIAGNOSTIC: does the cross-window lookup query make transactions of DIFFERENT users contend, and would narrowing it
 * by uid help? Runs the exact transaction shape of a bucket merge (read the bucket, run the lookup, write the bucket)
 * directly on the Firestore client, so the production code is not changed for the experiment. Variants:
 * NONE (no lookup), TOKENS (current: array-contains-any on uid-prefixed tokens), UID_SCOPED (uid equality + the same
 * array-contains-any). Each runs at 4, 8 and 16 concurrent users, 5 times. Every failed transaction is then retried
 * sequentially and the test checks nothing is lost or duplicated. Local emulator only; prints a table.
 */
@EnabledIfEnvironmentVariable(named = "FIRESTORE_EMULATOR_HOST", matches = ".+")
class FirestoreLookupContentionMatrixIT {

    private static Firestore firestore;
    private static final String COLLECTION = "glucoseLookupDiagnostic";

    enum Variant { NONE, TOKENS, UID_SCOPED }

    @BeforeAll
    static void connect() throws Exception {
        firestore = FirestoreOptions.newBuilder().setProjectId("demo-repocare-glucose")
                .setEmulatorHost(System.getenv("FIRESTORE_EMULATOR_HOST"))
                .setCredentials(new FirestoreOptions.EmulatorCredentials()).build().getService();
        firestore.collection("glucoseProbe").document("probe").get().get(30, TimeUnit.SECONDS);
    }

    @AfterAll
    static void close() throws Exception {
        firestore.close();
    }

    private record Result(int failures, long millis) {
    }

    /** One merge-shaped transaction for one user; returns normally or throws the transaction failure. */
    private void mergeShaped(Variant variant, String uid, String key) throws Exception {
        DocumentReference bucket = firestore.collection(COLLECTION).document(uid + "_bucket");
        String token = uid + "_" + key;
        firestore.runTransaction(transaction -> {
            DocumentSnapshot stored = transaction.get(bucket).get();
            if (variant == Variant.TOKENS) {
                transaction.get(firestore.collection(COLLECTION)
                        .whereArrayContainsAny("recordKeyTokens", List.of(token))).get();
            } else if (variant == Variant.UID_SCOPED) {
                Query scoped = firestore.collection(COLLECTION).whereEqualTo("uid", uid)
                        .whereArrayContainsAny("recordKeyTokens", List.of(token));
                transaction.get(scoped).get();
            }
            List<String> tokens = new ArrayList<>();
            if (stored.exists() && stored.get("recordKeyTokens") instanceof List<?> existing) {
                existing.forEach(item -> tokens.add(String.valueOf(item)));
            }
            if (!tokens.contains(token)) {
                tokens.add(token);
            }
            transaction.set(bucket, Map.of("uid", uid, "recordKeyTokens", tokens));
            return null;
        }).get(60, TimeUnit.SECONDS);
    }

    private Result run(Variant variant, int users) throws Exception {
        List<String> uids = new ArrayList<>();
        for (int i = 0; i < users; i++) {
            uids.add("diag-" + UUID.randomUUID());
        }
        String key = "k-" + UUID.randomUUID();
        ExecutorService pool = Executors.newFixedThreadPool(users);
        List<String> failed = new ArrayList<>();
        long started = System.nanoTime();
        try {
            List<Callable<Boolean>> tasks = new ArrayList<>();
            for (String uid : uids) {
                tasks.add(() -> {
                    try {
                        mergeShaped(variant, uid, key);
                        return true;
                    } catch (Exception failure) {
                        return false;
                    }
                });
            }
            List<Future<Boolean>> results = pool.invokeAll(tasks);
            for (int i = 0; i < results.size(); i++) {
                if (!results.get(i).get()) {
                    failed.add(uids.get(i));
                }
            }
        } finally {
            pool.shutdownNow();
        }
        long millis = (System.nanoTime() - started) / 1_000_000;
        // Recovery: what the next synchronization does, sequentially.
        for (String uid : failed) {
            mergeShaped(variant, uid, key);
        }
        for (String uid : uids) {
            DocumentSnapshot stored = firestore.collection(COLLECTION).document(uid + "_bucket").get()
                    .get(30, TimeUnit.SECONDS);
            assertThat(stored.get("recordKeyTokens")).as("no loss, no duplicate").isEqualTo(List.of(uid + "_" + key));
        }
        return new Result(failed.size(), millis);
    }

    @Test
    void matrix() throws Exception {
        System.out.println("MATRIX variant      users  run  failures  millis");
        for (Variant variant : Variant.values()) {
            for (int users : new int[] {4, 8, 16}) {
                int totalFailures = 0;
                long totalMillis = 0;
                for (int repeat = 1; repeat <= 5; repeat++) {
                    Result result = run(variant, users);
                    totalFailures += result.failures();
                    totalMillis += result.millis();
                    System.out.printf("MATRIX %-11s %5d %4d %9d %7d%n", variant, users, repeat, result.failures(),
                            result.millis());
                }
                System.out.printf("MATRIX-SUMMARY %-11s users=%2d failures=%2d/%d avgMillis=%d%n", variant, users,
                        totalFailures, users * 5, totalMillis / 5);
            }
        }
        System.out.println("MATRIX finished at " + Instant.now());
    }
}
