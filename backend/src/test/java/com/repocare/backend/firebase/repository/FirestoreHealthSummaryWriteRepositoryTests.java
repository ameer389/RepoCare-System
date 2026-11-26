package com.repocare.backend.firebase.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.google.api.core.ApiFutures;
import com.google.cloud.Timestamp;
import com.google.cloud.firestore.CollectionReference;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.SetOptions;
import com.google.cloud.firestore.Transaction;
import com.google.cloud.firestore.WriteResult;
import com.repocare.backend.firebase.FirestorePersistenceException;
import com.repocare.backend.firebase.document.AttentionItemDocument;
import com.repocare.backend.firebase.document.BiomarkerHighlightDocument;
import com.repocare.backend.firebase.document.ConnectedDeviceSummaryDocument;
import com.repocare.backend.firebase.document.HealthAlertSummaryDocument;
import com.repocare.backend.firebase.document.HealthSummaryDocument;
import com.repocare.backend.firebase.document.ScoreBasisItemDocument;
import com.repocare.backend.firebase.document.ScoreHistoryItemDocument;
import com.repocare.backend.firebase.document.ValueComparator;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class FirestoreHealthSummaryWriteRepositoryTests {

    private static final String UID = "firebase-uid-123";
    private static final LocalDate REPORT_DATE = LocalDate.parse("2026-06-20");

    private Firestore firestore;
    private DocumentReference documentReference;
    private FirestoreHealthSummaryWriteRepository repository;

    @BeforeEach
    void setUp() {
        firestore = mock(Firestore.class);
        CollectionReference collectionReference = mock(CollectionReference.class);
        documentReference = mock(DocumentReference.class);

        when(firestore.collection("healthSummary")).thenReturn(collectionReference);
        when(collectionReference.document(UID)).thenReturn(documentReference);
        when(documentReference.set(anyMap())).thenReturn(ApiFutures.immediateFuture(mock(WriteResult.class)));

        repository = new FirestoreHealthSummaryWriteRepository(firestore);
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    void replaceWritesWholeDocumentAtFirebaseUidWithOneSet() {
        repository.replace(fullDocument());

        ArgumentCaptor<Map> captor = ArgumentCaptor.forClass(Map.class);
        verify(documentReference, times(1)).set(captor.capture());
        verify(documentReference, never()).set(anyMap(), any(SetOptions.class));
        verify(documentReference, never()).update(anyMap());
        Map<String, Object> data = captor.getValue();
        assertThat(data.keySet()).containsExactly(
                "uid", "healthScore", "scoreBasis", "overallStatus", "attentionItems", "latestSummary",
                "latestReportId", "latestReportDate", "latestBiomarkers", "activeAlerts", "connectedDevices",
                "lastSensorSync", "scoreHistory", "lastUpdated");
        assertThat(data.get("uid")).isEqualTo(UID);
        assertThat(data.get("healthScore")).isEqualTo(87);
        assertThat(data.get("overallStatus")).isEqualTo("ATTENTION");
        assertThat(data.get("latestReportDate")).isEqualTo("2026-06-20");
        assertThat(data.get("lastSensorSync")).isNull();
        assertThat(data.get("lastUpdated")).isEqualTo(Timestamp.parseTimestamp("2026-07-03T17:30:00Z"));
        assertThat((List<Map<String, Object>>) data.get("scoreBasis")).containsExactly(
                item("component", "BMI", "status", "USED", "points", 100, "reason", null,
                        "sourceType", "PROFILE", "sourceReportId", null, "reportDate", null),
                item("component", "GLUCOSE", "status", "UNAVAILABLE", "points", null, "reason", "RESULT_NOT_SCORABLE",
                        "sourceType", "MEDICAL_REPORT", "sourceReportId", "rep-1", "reportDate", "2026-06-20"));
        assertThat((List<Map<String, Object>>) data.get("attentionItems")).containsExactly(
                item("type", "MEDICAL_REPORT", "panel", "BLOOD_GLUCOSE", "count", 1,
                        "sourceReportId", "rep-1", "reportDate", "2026-06-20"));
        assertThat((List<Map<String, Object>>) data.get("latestBiomarkers"))
                .extracting(highlight -> highlight.get("valueComparator"))
                .containsExactly("GT", null);
        assertThat((List<Map<String, Object>>) data.get("latestBiomarkers")).allSatisfy(
                highlight -> assertThat(highlight).containsKey("valueComparator"));
        assertThat((List<Map<String, Object>>) data.get("activeAlerts")).singleElement()
                .satisfies(alert -> assertThat(alert.get("alertId")).isEqualTo("alert-1"));
        assertThat((List<Map<String, Object>>) data.get("connectedDevices")).singleElement()
                .satisfies(device -> assertThat(device.get("lastSyncAt"))
                        .isEqualTo(Timestamp.parseTimestamp("2026-07-03T16:20:00Z")));
        assertThat((List<Map<String, Object>>) data.get("scoreHistory")).containsExactly(
                item("date", "2026-07-03", "score", 87, "scoreVersion", "REPOCARE_HS_V1"));
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    void replaceWritesEmptyListsForMissingLists() {
        repository.replace(new HealthSummaryDocument(
                null, UID, null, null, "INCOMPLETE", null, "Summary.", null, null, null, null, null, null, null, null));

        ArgumentCaptor<Map> captor = ArgumentCaptor.forClass(Map.class);
        verify(documentReference).set(captor.capture());
        Map<String, Object> data = captor.getValue();
        assertThat(data).containsEntry("scoreBasis", List.of())
                .containsEntry("attentionItems", List.of())
                .containsEntry("latestBiomarkers", List.of())
                .containsEntry("activeAlerts", List.of())
                .containsEntry("connectedDevices", List.of())
                .containsEntry("scoreHistory", List.of())
                .containsEntry("healthScore", null)
                .containsEntry("lastUpdated", null);
    }

    @Test
    void replaceRequiresUid() {
        assertThatThrownBy(() -> repository.replace(new HealthSummaryDocument(
                null, " ", null, null, "INCOMPLETE", null, null, null, null, null, null, null, null, null, null)))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(firestore);
    }

    @Test
    void writeFailureMapsToPersistenceException() {
        when(documentReference.set(anyMap()))
                .thenReturn(ApiFutures.immediateFailedFuture(new IllegalStateException("down")));

        assertThatThrownBy(() -> repository.replace(fullDocument()))
                .isInstanceOf(FirestorePersistenceException.class)
                .hasMessage("Failed to write health summary.");
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    void mergingReplaceReadsStoredHistoryInsideTheTransactionAndWritesTheMergedDocument() throws Exception {
        Transaction transaction = mock(Transaction.class);
        DocumentSnapshot stored = mock(DocumentSnapshot.class);
        when(stored.exists()).thenReturn(true);
        when(stored.get("scoreHistory")).thenReturn(List.of(
                Map.of("date", "2026-07-04", "score", 90, "scoreVersion", "REPOCARE_HS_V1")));
        when(transaction.get(documentReference)).thenReturn(ApiFutures.immediateFuture(stored));
        when(firestore.runTransaction(any())).thenAnswer(invocation -> {
            Transaction.Function<HealthSummaryDocument> function = invocation.getArgument(0);
            return ApiFutures.immediateFuture(function.updateCallback(transaction));
        });
        List<List<ScoreHistoryItemDocument>> seen = new java.util.ArrayList<>();

        HealthSummaryDocument written = repository.replaceMergingScoreHistory(fullDocument(), history -> {
            seen.add(history);
            return List.of(history.get(0),
                    new ScoreHistoryItemDocument(LocalDate.parse("2026-07-03"), 87, "REPOCARE_HS_V1"));
        });

        assertThat(seen).containsExactly(List.of(
                new ScoreHistoryItemDocument(LocalDate.parse("2026-07-04"), 90, "REPOCARE_HS_V1")));
        assertThat(written.scoreHistory()).hasSize(2);
        assertThat(written.healthScore()).isEqualTo(87);
        ArgumentCaptor<Map> captor = ArgumentCaptor.forClass(Map.class);
        verify(transaction).set(org.mockito.ArgumentMatchers.eq(documentReference), captor.capture());
        verify(documentReference, never()).set(anyMap());
        assertThat((List<Map<String, Object>>) captor.getValue().get("scoreHistory")).containsExactly(
                item("date", "2026-07-04", "score", 90, "scoreVersion", "REPOCARE_HS_V1"),
                item("date", "2026-07-03", "score", 87, "scoreVersion", "REPOCARE_HS_V1"));
    }

    @Test
    void mergingReplaceStartsFromEmptyHistoryWhenNoDocumentIsStored() throws Exception {
        Transaction transaction = mock(Transaction.class);
        DocumentSnapshot stored = mock(DocumentSnapshot.class);
        when(stored.exists()).thenReturn(false);
        when(transaction.get(documentReference)).thenReturn(ApiFutures.immediateFuture(stored));
        when(firestore.runTransaction(any())).thenAnswer(invocation -> {
            @SuppressWarnings("unchecked")
            Transaction.Function<HealthSummaryDocument> function = invocation.getArgument(0);
            return ApiFutures.immediateFuture(function.updateCallback(transaction));
        });

        HealthSummaryDocument written = repository.replaceMergingScoreHistory(fullDocument(), history -> {
            assertThat(history).isEmpty();
            return history;
        });

        assertThat(written.scoreHistory()).isEmpty();
    }

    @Test
    void mergingReplaceFailureMapsToPersistenceException() {
        when(firestore.runTransaction(any()))
                .thenReturn(ApiFutures.immediateFailedFuture(new IllegalStateException("contention")));

        assertThatThrownBy(() -> repository.replaceMergingScoreHistory(fullDocument(), history -> history))
                .isInstanceOf(FirestorePersistenceException.class)
                .hasMessage("Failed to write health summary.");
    }

    private HealthSummaryDocument fullDocument() {
        return new HealthSummaryDocument(
                UID,
                UID,
                87,
                List.of(
                        new ScoreBasisItemDocument("BMI", "USED", 100, null, "PROFILE", null, null),
                        new ScoreBasisItemDocument("GLUCOSE", "UNAVAILABLE", null, "RESULT_NOT_SCORABLE",
                                "MEDICAL_REPORT", "rep-1", REPORT_DATE)),
                "ATTENTION",
                List.of(new AttentionItemDocument("MEDICAL_REPORT", "BLOOD_GLUCOSE", 1, "rep-1", REPORT_DATE)),
                "Summary.",
                "rep-1",
                REPORT_DATE,
                List.of(
                        new BiomarkerHighlightDocument("EGFR", "eGFR", 60.0, ValueComparator.GT,
                                "mL/min/1.73m2", "NORMAL", "rep-1", REPORT_DATE),
                        new BiomarkerHighlightDocument("HDL_C", "HDL Cholesterol", null, null,
                                "mg/dL", null, "rep-1", REPORT_DATE)),
                List.of(new HealthAlertSummaryDocument(
                        "alert-1", "Glucose needs attention", "Message", "MEDIUM", "MEDICAL_REPORT", "rep-1")),
                List.of(new ConnectedDeviceSummaryDocument(
                        "dev-1", "Oximeter Sensor", Instant.parse("2026-07-03T16:20:00Z"), "SYNCED")),
                null,
                List.of(new ScoreHistoryItemDocument(LocalDate.parse("2026-07-03"), 87, "REPOCARE_HS_V1")),
                Instant.parse("2026-07-03T17:30:00Z"));
    }

    private Map<String, Object> item(Object... keyValues) {
        Map<String, Object> map = new HashMap<>();
        for (int i = 0; i < keyValues.length; i += 2) {
            map.put((String) keyValues[i], keyValues[i + 1]);
        }
        return map;
    }
}
