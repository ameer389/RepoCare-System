package com.repocare.backend.firebase.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.google.api.core.ApiFutures;
import com.google.cloud.Timestamp;
import com.google.cloud.firestore.CollectionReference;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.Transaction;
import com.google.cloud.firestore.WriteBatch;
import com.google.cloud.firestore.WriteResult;
import com.repocare.backend.firebase.FirestorePersistenceException;
import com.repocare.backend.firebase.document.SensorReadingDocument;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class FirestoreSensorReadingSubmissionRepositoryTests {

    private static final Instant NOW = Instant.parse("2026-11-22T10:00:00Z");
    private static final Timestamp NOW_TIMESTAMP = Timestamp.ofTimeSecondsAndNanos(NOW.getEpochSecond(), NOW.getNano());

    private Firestore firestore;
    private DocumentReference readingReference;
    private DocumentReference deviceReference;
    private WriteBatch writeBatch;
    private FirestoreSensorReadingSubmissionRepository repository;

    @BeforeEach
    void setUp() {
        firestore = mock(Firestore.class);
        CollectionReference readings = mock(CollectionReference.class);
        CollectionReference devices = mock(CollectionReference.class);
        readingReference = mock(DocumentReference.class);
        deviceReference = mock(DocumentReference.class);
        writeBatch = mock(WriteBatch.class);

        when(firestore.collection("sensorReadings")).thenReturn(readings);
        when(firestore.collection("devices")).thenReturn(devices);
        when(readings.document("reading_1")).thenReturn(readingReference);
        when(devices.document("firestore-doc-7")).thenReturn(deviceReference);
        when(firestore.batch()).thenReturn(writeBatch);

        repository = new FirestoreSensorReadingSubmissionRepository(firestore);
    }

    // ---- SD-1: create-if-absent transaction -----------------------------------------------------------------------

    @Test
    @SuppressWarnings("unchecked")
    void createIfAbsentCreatesTheReadingAndMarksTheDeviceSyncedInOneTransaction() throws Exception {
        Transaction transaction = transactionReading(false);

        assertThat(repository.createReadingIfAbsentAndMarkDeviceSynced(reading(), "firestore-doc-7", NOW)).isEmpty();

        ArgumentCaptor<Map<String, Object>> readingData = ArgumentCaptor.forClass(Map.class);
        verify(transaction).create(eq(readingReference), readingData.capture());
        assertThat(readingData.getValue()).containsEntry("uid", "uid-123").containsEntry("readingId", "reading_1");
        ArgumentCaptor<Map<String, Object>> deviceData = ArgumentCaptor.forClass(Map.class);
        verify(transaction).update(eq(deviceReference), deviceData.capture());
        assertThat(deviceData.getValue()).containsEntry("status", "SYNCED").containsEntry("lastSyncAt", NOW_TIMESTAMP);
        verify(firestore, never()).batch();
    }

    @Test
    void createIfAbsentReturnsTheStoredReadingAndWritesNothingWhenTheIdExists() throws Exception {
        Transaction transaction = transactionReading(true);

        var stored = repository.createReadingIfAbsentAndMarkDeviceSynced(reading(), "firestore-doc-7", NOW);

        assertThat(stored).hasValueSatisfying(document -> {
            assertThat(document.readingId()).isEqualTo("reading_1");
            assertThat(document.uid()).isEqualTo("uid-123");
            assertThat(document.value()).isEqualTo(78.0);
        });
        verify(transaction, never()).create(any(DocumentReference.class), anyMap());
        verify(transaction, never()).update(any(DocumentReference.class), anyMap());
    }

    @Test
    void createIfAbsentFailureMapsToPersistenceException() {
        when(firestore.runTransaction(any())).thenReturn(ApiFutures.immediateFailedFuture(
                new IllegalStateException("device missing")));

        assertThatThrownBy(() -> repository.createReadingIfAbsentAndMarkDeviceSynced(reading(), "firestore-doc-7",
                NOW))
                .isInstanceOf(FirestorePersistenceException.class)
                .hasMessage("Failed to save sensor reading.");
    }

    private Transaction transactionReading(boolean exists) throws Exception {
        Transaction transaction = mock(Transaction.class);
        DocumentSnapshot snapshot = mock(DocumentSnapshot.class);
        when(snapshot.exists()).thenReturn(exists);
        when(snapshot.getId()).thenReturn("reading_1");
        when(snapshot.getData()).thenReturn(Map.of("uid", "uid-123", "readingId", "reading_1", "deviceId", "dev-2",
                "readingType", "heartRate", "value", 78.0, "unit", "bpm", "quality", "VALID",
                "source", "FLUTTER_BLE"));
        when(transaction.get(readingReference)).thenReturn(ApiFutures.immediateFuture(snapshot));
        when(firestore.runTransaction(any())).thenAnswer(invocation -> {
            @SuppressWarnings("unchecked")
            Transaction.Function<Object> function = invocation.getArgument(0);
            return ApiFutures.immediateFuture(function.updateCallback(transaction));
        });
        return transaction;
    }

    @Test
    void writesReadingAndDeviceSyncInOneBatchWithOneCommit() {
        when(writeBatch.commit()).thenReturn(ApiFutures.immediateFuture(List.of(mock(WriteResult.class))));

        repository.saveReadingAndMarkDeviceSynced(reading(), "firestore-doc-7", NOW);

        verify(firestore, times(1)).batch();
        verify(writeBatch, times(1)).commit();

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> readingData = ArgumentCaptor.forClass(Map.class);
        verify(writeBatch).set(eq(readingReference), readingData.capture());
        assertThat(readingData.getValue())
                .containsEntry("uid", "uid-123")
                .containsEntry("readingId", "reading_1")
                .containsEntry("deviceId", "dev-2")
                .containsEntry("readingType", "heartRate")
                .containsEntry("unit", "bpm")
                .containsEntry("quality", "VALID")
                .containsEntry("source", "FLUTTER_BLE")
                .containsEntry("receivedAt", NOW_TIMESTAMP)
                .containsEntry("syncBatchId", null);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> deviceUpdate = ArgumentCaptor.forClass(Map.class);
        verify(writeBatch).update(eq(deviceReference), deviceUpdate.capture());
        assertThat(deviceUpdate.getValue()).containsOnly(
                Map.entry("lastSyncAt", NOW_TIMESTAMP),
                Map.entry("status", "SYNCED"),
                Map.entry("updatedAt", NOW_TIMESTAMP));
    }

    @Test
    void failedCommitThrowsSoNeitherWriteIsReportedAsSaved() {
        when(writeBatch.commit()).thenReturn(ApiFutures.immediateFailedFuture(
                new ExecutionException("batch failed", new RuntimeException("device document not found"))));

        assertThatThrownBy(() -> repository.saveReadingAndMarkDeviceSynced(reading(), "firestore-doc-7", NOW))
                .isInstanceOf(FirestorePersistenceException.class)
                .hasMessage("Failed to save sensor reading.");
        verify(writeBatch, times(1)).commit();
    }

    private SensorReadingDocument reading() {
        return new SensorReadingDocument("reading_1", "uid-123", "reading_1", "dev-2", "Heart Rate Sensor",
                "heartRate", 78.0, "bpm", "VALID", "FLUTTER_BLE", NOW, NOW, null);
    }
}
