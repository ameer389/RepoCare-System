package com.repocare.backend.firebase.repository;

import static com.repocare.backend.glucose.GlucoseFixtures.NIGHTSCOUT;
import static com.repocare.backend.glucose.GlucoseFixtures.NOW;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.google.api.core.ApiFutures;
import com.google.cloud.Timestamp;
import com.google.cloud.firestore.CollectionReference;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.Transaction;
import com.repocare.backend.firebase.FirestorePersistenceException;
import com.repocare.backend.glucose.GlucoseFixtures;
import com.repocare.backend.glucose.ingest.CheckpointAdvance;
import com.repocare.backend.glucose.ingest.CheckpointStatus;
import com.repocare.backend.glucose.ingest.GlucoseBuckets;
import com.repocare.backend.glucose.ingest.GlucoseCollection;
import com.repocare.backend.glucose.ingest.IngestionStatus;
import com.repocare.backend.glucose.ingest.RecordOutcome;
import com.repocare.backend.glucose.ingest.RunSummary;
import com.repocare.backend.glucose.model.GlucoseReading;
import com.repocare.backend.glucose.model.TreatmentEvent;
import com.repocare.backend.glucose.normalize.GlucoseNormalizer;
import com.repocare.backend.glucose.normalize.GlucoseValidationProperties;
import com.repocare.backend.glucose.normalize.TreatmentNormalizer;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * The Firestore adapters against a MOCKED Firestore client: document IDs, stored field shapes, transaction use and
 * ownership checks. Real Firestore semantics are covered by {@link FirestoreGlucoseEmulatorIT}.
 */
class FirestoreGlucoseRepositoryTests {

    private static final String UID = "user-a";
    private static final Instant BUCKET = Instant.parse("2026-11-30T06:00:00Z");

    private final Firestore firestore = mock(Firestore.class);
    private final Transaction transaction = mock(Transaction.class);
    private final Map<String, CollectionReference> collections = new HashMap<>();
    private final Map<String, DocumentReference> references = new HashMap<>();
    private final Map<String, DocumentSnapshot> snapshots = new HashMap<>();
    private final List<List<Object>> lookups = new ArrayList<>();
    private final GlucoseNormalizer glucose = new GlucoseNormalizer(GlucoseValidationProperties.defaults());
    private final TreatmentNormalizer treatments = new TreatmentNormalizer(GlucoseValidationProperties.defaults());

    @BeforeEach
    void setUp() {
        when(firestore.collection(any())).thenAnswer(invocation -> collection(invocation.getArgument(0)));
        when(firestore.runTransaction(any())).thenAnswer(invocation -> {
            Transaction.Function<?> function = invocation.getArgument(0);
            try {
                return ApiFutures.immediateFuture(function.updateCallback(transaction));
            } catch (Exception failure) {
                // The real SDK reports an exception thrown in the transaction body as a failed future.
                return ApiFutures.immediateFailedFuture(failure);
            }
        });
    }

    private CollectionReference collection(String name) {
        return collections.computeIfAbsent(name, key -> {
            CollectionReference collection = mock(CollectionReference.class);
            when(collection.document(any())).thenAnswer(invocation -> reference(key + "/" + invocation.getArgument(0)));
            // The moved-record lookup finds no other bucket here; real lookups run in FirestoreGlucoseEmulatorIT.
            com.google.cloud.firestore.Query lookup = mock(com.google.cloud.firestore.Query.class);
            com.google.cloud.firestore.QuerySnapshot none = mock(com.google.cloud.firestore.QuerySnapshot.class);
            when(none.getDocuments()).thenReturn(List.of());
            when(collection.whereArrayContainsAny(any(String.class), any(List.class))).thenAnswer(invocation -> {
                lookups.add(new ArrayList<Object>((List<?>) invocation.getArgument(1)));
                return lookup;
            });
            when(transaction.get(lookup)).thenReturn(ApiFutures.immediateFuture(none));
            return collection;
        });
    }

    private DocumentReference reference(String path) {
        return references.computeIfAbsent(path, key -> {
            DocumentReference reference = mock(DocumentReference.class);
            when(reference.getId()).thenReturn(key.substring(key.indexOf('/') + 1));
            when(reference.getPath()).thenReturn(key);
            when(transaction.get(reference)).thenAnswer(invocation -> ApiFutures.immediateFuture(snapshot(key)));
            when(reference.get()).thenAnswer(invocation -> ApiFutures.immediateFuture(snapshot(key)));
            return reference;
        });
    }

    private DocumentSnapshot snapshot(String path) {
        return snapshots.computeIfAbsent(path, key -> {
            DocumentSnapshot missing = mock(DocumentSnapshot.class);
            when(missing.exists()).thenReturn(false);
            return missing;
        });
    }

    private void stored(String path, Map<String, Object> data) {
        DocumentSnapshot snapshot = mock(DocumentSnapshot.class);
        when(snapshot.exists()).thenReturn(true);
        when(snapshot.getId()).thenReturn(path.substring(path.indexOf('/') + 1));
        when(snapshot.getData()).thenReturn(data);
        snapshots.put(path, snapshot);
    }

    private GlucoseReading reading(String id, int minute, double value) {
        return glucose.normalize(NIGHTSCOUT, GlucoseFixtures.reading(id, BUCKET.plusSeconds(60L * minute), value),
                NOW).value();
    }

    private String readingPath(String uid, Instant bucket) {
        return "glucoseReadings/" + GlucoseBuckets.documentId(uid, NIGHTSCOUT, bucket);
    }

    @Nested
    class Records {

        private final FirestoreGlucoseRecordRepository repository = new FirestoreGlucoseRecordRepository(firestore, java.time.Duration.ofSeconds(5));

        @Test
        @SuppressWarnings("unchecked")
        void aNewBucketIsWrittenInOneTransactionWithItsOwnerAndRecords() {
            var result = repository.mergeReadings(UID, NIGHTSCOUT, BUCKET,
                    List.of(reading("b", 10, 120), reading("a", 5, 110)), NOW, null);

            assertThat(result.outcomes()).containsExactly(RecordOutcome.ACCEPTED, RecordOutcome.ACCEPTED);
            assertThat(result.written()).isTrue();
            ArgumentCaptor<Map<String, Object>> data = ArgumentCaptor.forClass(Map.class);
            verify(transaction).set(eq(references.get(readingPath(UID, BUCKET))), data.capture());
            assertThat(references.get(readingPath(UID, BUCKET)).getId())
                    .isEqualTo("user-a_NIGHTSCOUT_site-1_2026113006");
            assertThat(data.getValue()).containsEntry("uid", UID).containsEntry("provider", "NIGHTSCOUT")
                    .containsEntry("connectionId", "site-1").containsEntry("bucketSize", "PT6H")
                    .containsEntry("recordCount", 2L).containsEntry("countableCount", 2L)
                    .containsEntry("bucketStart", Timestamp.ofTimeSecondsAndNanos(BUCKET.getEpochSecond(), 0));
            List<Map<String, Object>> records = (List<Map<String, Object>>) data.getValue().get("records");
            assertThat(records).extracting(record -> record.get("valueMgDl")).containsExactly(110.0, 120.0);
            assertThat(records.get(0)).containsEntry("sourceRecordId", "a").containsEntry("trend", "FLAT")
                    .containsEntry("countable", true).doesNotContainKey("conflict").doesNotContainKey("revisedAt");
            // Both new source-id records were looked up by user-scoped token, and the bucket now lists them.
            List<String> tokens = List.of("user-a_" + reading("a", 5, 110).recordKey(),
                    "user-a_" + reading("b", 10, 120).recordKey());
            assertThat(lookups).singleElement().satisfies(values -> assertThat(values).asInstanceOf(
                    org.assertj.core.api.InstanceOfAssertFactories.list(String.class))
                    .containsExactlyInAnyOrderElementsOf(tokens));
            assertThat((List<String>) data.getValue().get("recordKeyTokens"))
                    .containsExactlyInAnyOrderElementsOf(tokens);
        }

        @Test
        void reMergingStoredRecordsWritesNothing() {
            List<GlucoseReading> batch = List.of(reading("a", 5, 110));
            stored(readingPath(UID, BUCKET), FirestoreGlucoseMapper.bucketData(UID, NIGHTSCOUT, BUCKET, batch, NOW,
                    FirestoreGlucoseMapper::readingData));

            var result = repository.mergeReadings(UID, NIGHTSCOUT, BUCKET, batch, NOW.plusSeconds(60), null);

            assertThat(result.outcomes()).containsExactly(RecordOutcome.DUPLICATE);
            assertThat(result.written()).isFalse();
            verify(transaction, never()).set(any(DocumentReference.class), any(Map.class));
        }

        @Test
        void aBucketOwnedBySomeoneElseIsNeverWritten() {
            stored(readingPath(UID, BUCKET), FirestoreGlucoseMapper.bucketData("user-b", NIGHTSCOUT, BUCKET,
                    List.of(reading("a", 5, 110)), NOW, FirestoreGlucoseMapper::readingData));

            assertThatThrownBy(() -> repository.mergeReadings(UID, NIGHTSCOUT, BUCKET,
                    List.of(reading("x", 7, 99)), NOW, null)).isInstanceOf(FirestorePersistenceException.class);
            verify(transaction, never()).set(any(DocumentReference.class), any(Map.class));
        }

        @Test
        void recordsOutsideTheBucketAndBadIdsAreRefusedBeforeTouchingFirestore() {
            assertThatThrownBy(() -> repository.mergeReadings(UID, NIGHTSCOUT, BUCKET,
                    List.of(reading("a", 400, 110)), NOW, null)).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> repository.mergeReadings(UID, NIGHTSCOUT, BUCKET.plusSeconds(60), List.of(),
                    NOW, null)).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> repository.mergeReadings("../x", NIGHTSCOUT, BUCKET, List.of(), NOW, null))
                    .isInstanceOf(IllegalArgumentException.class);
            verifyNoInteractions(firestore);
        }

        @Test
        @SuppressWarnings("unchecked")
        void treatmentAmountsKeepMissingAndZeroApart() {
            TreatmentEvent zeroCarbs = treatments.normalize(NIGHTSCOUT, List.of(GlucoseFixtures.carbs("t-1",
                    BUCKET.plusSeconds(60), 0)), NOW).get(0).value();

            repository.mergeTreatments(UID, NIGHTSCOUT, BUCKET, List.of(zeroCarbs), NOW, null);

            ArgumentCaptor<Map<String, Object>> data = ArgumentCaptor.forClass(Map.class);
            verify(transaction).set(any(DocumentReference.class), data.capture());
            Map<String, Object> record = ((List<Map<String, Object>>) data.getValue().get("records")).get(0);
            assertThat(record).containsEntry("carbsGrams", 0.0).doesNotContainKey("insulinUnits")
                    .doesNotContainKey("insulinMeasure").doesNotContainKey("bolusInitiation");
            assertThat(FirestoreGlucoseMapper.treatments(data.getValue(), NIGHTSCOUT)).containsExactly(zeroCarbs);
        }

        @Test
        void aRangeIsReadByExactBucketIdsAndForeignOrOutOfRangeRecordsAreDropped() {
            Instant second = BUCKET.plus(GlucoseBuckets.SIZE);
            stored(readingPath(UID, BUCKET), FirestoreGlucoseMapper.bucketData(UID, NIGHTSCOUT, BUCKET,
                    List.of(reading("a", 5, 110), reading("b", 300, 140)), NOW, FirestoreGlucoseMapper::readingData));
            // A document at user A's id that claims another owner is ignored.
            stored(readingPath(UID, second), FirestoreGlucoseMapper.bucketData("user-b", NIGHTSCOUT, second,
                    List.of(), NOW, FirestoreGlucoseMapper::readingData));
            List<String> requested = new ArrayList<>();
            when(firestore.getAll(any(DocumentReference[].class))).thenAnswer(invocation -> {
                List<DocumentSnapshot> result = new ArrayList<>();
                for (Object argument : invocation.getArguments()) {
                    for (DocumentReference reference : argument instanceof DocumentReference[] array
                            ? Arrays.asList(array) : List.of((DocumentReference) argument)) {
                        requested.add(reference.getPath());
                        result.add(snapshot(reference.getPath()));
                    }
                }
                return ApiFutures.immediateFuture(result);
            });

            List<GlucoseReading> found = repository.findReadings(UID, NIGHTSCOUT, BUCKET,
                    BUCKET.plus(Duration.ofHours(4)));

            assertThat(requested).containsExactly(readingPath(UID, BUCKET));
            assertThat(found).extracting(GlucoseReading::recordKey).containsExactly(reading("a", 5, 110).recordKey());

            requested.clear();
            assertThat(repository.findReadings(UID, NIGHTSCOUT, BUCKET, second.plus(Duration.ofHours(1))))
                    .hasSize(2);
            assertThat(requested).containsExactly(readingPath(UID, BUCKET), readingPath(UID, second));
        }

        @Test
        void unboundedReadsAreRefused() {
            assertThatThrownBy(() -> repository.findReadings(UID, NIGHTSCOUT, BUCKET.minus(Duration.ofDays(100)),
                    BUCKET)).isInstanceOf(IllegalArgumentException.class);
            verifyNoInteractions(firestore);
        }
    }

    @Nested
    class Sources {

        private final FirestoreGlucoseSourceRepository repository = new FirestoreGlucoseSourceRepository(firestore, java.time.Duration.ofSeconds(5));
        private final RunSummary success = new RunSummary(NOW, IngestionStatus.SUCCEEDED, 3, 3, 0, 0, 0, 0, 0, 0, 0,
                Map.of(), BUCKET, BUCKET.plusSeconds(600), null);

        @Test
        @SuppressWarnings("unchecked")
        void theFirstRunCreatesTheSourceDocumentAndAdvancesTheCheckpoint() {
            CheckpointStatus status = repository.recordRun(UID, NIGHTSCOUT, GlucoseCollection.READINGS, success,
                    new CheckpointAdvance(0, NOW), NOW, null);

            assertThat(status).isEqualTo(CheckpointStatus.ADVANCED);
            ArgumentCaptor<Map<String, Object>> data = ArgumentCaptor.forClass(Map.class);
            verify(transaction).set(eq(references.get("glucoseSources/user-a_NIGHTSCOUT_site-1")), data.capture());
            Map<String, Object> readings = (Map<String, Object>) data.getValue().get("readings");
            assertThat(data.getValue()).containsEntry("uid", UID).doesNotContainKey("treatments");
            assertThat(readings).containsEntry("checkpointVersion", 1L)
                    .containsEntry("watermark", Timestamp.ofTimeSecondsAndNanos(NOW.getEpochSecond(), 0));
            assertThat((Map<String, Object>) readings.get("lastRun")).containsEntry("status", "SUCCEEDED")
                    .containsEntry("accepted", 3L);
        }

        @Test
        void anotherUsersSourceDocumentIsNeitherReadNorOverwritten() {
            var foreign = com.repocare.backend.firebase.document.GlucoseSourceDocument.empty("user-b", NIGHTSCOUT,
                    NOW);
            stored("glucoseSources/user-a_NIGHTSCOUT_site-1", FirestoreGlucoseMapper.sourceData(foreign));

            assertThat(repository.find(UID, NIGHTSCOUT)).isEmpty();
            assertThatThrownBy(() -> repository.recordRun(UID, NIGHTSCOUT, GlucoseCollection.READINGS, success, null,
                    NOW, null)).isInstanceOf(FirestorePersistenceException.class);
            verify(transaction, never()).set(any(DocumentReference.class), any(Map.class));
        }
    }
}
