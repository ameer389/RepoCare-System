package com.repocare.backend.firebase.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.google.api.core.ApiFutures;
import com.google.cloud.Timestamp;
import com.google.cloud.firestore.CollectionReference;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import com.repocare.backend.firebase.FirestorePersistenceException;
import com.repocare.backend.firebase.document.AttentionItemDocument;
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

class FirestoreHealthSummaryReadRepositoryTests {

    private static final String UID = "firebase-uid-123";

    private DocumentReference documentReference;
    private DocumentSnapshot snapshot;
    private FirestoreHealthSummaryReadRepository repository;

    @BeforeEach
    void setUp() {
        Firestore firestore = mock(Firestore.class);
        CollectionReference collectionReference = mock(CollectionReference.class);
        documentReference = mock(DocumentReference.class);
        snapshot = mock(DocumentSnapshot.class);

        when(firestore.collection("healthSummary")).thenReturn(collectionReference);
        when(collectionReference.document(UID)).thenReturn(documentReference);
        when(documentReference.get()).thenReturn(ApiFutures.immediateFuture(snapshot));
        when(snapshot.getId()).thenReturn(UID);

        repository = new FirestoreHealthSummaryReadRepository(firestore);
    }

    @Test
    void missingDocumentReturnsEmpty() {
        when(snapshot.exists()).thenReturn(false);

        assertThat(repository.findByUid(UID)).isEmpty();
        verify(documentReference).get();
    }

    @Test
    void readsCurrentDocumentAtFirebaseUidIncludingNewFields() {
        when(snapshot.exists()).thenReturn(true);
        Map<String, Object> data = olderDocumentData();
        data.put("scoreBasis", List.of(Map.of(
                "component", "GLUCOSE",
                "status", "USED",
                "points", 60L,
                "sourceType", "MEDICAL_REPORT",
                "sourceReportId", "rep-1",
                "reportDate", "2026-06-20")));
        data.put("attentionItems", List.of(Map.of(
                "type", "MEDICAL_REPORT",
                "panel", "BLOOD_GLUCOSE",
                "count", 1L,
                "sourceReportId", "rep-1",
                "reportDate", "2026-06-20")));
        data.put("latestBiomarkers", List.of(
                highlight("EGFR", 60.0, "GT"),
                highlight("HGB", 14.2, "EQ")));
        data.put("scoreHistory", List.of(Map.of("date", "2026-07-03", "score", 87L, "scoreVersion", "REPOCARE_HS_V1")));
        when(snapshot.getData()).thenReturn(data);

        HealthSummaryDocument document = repository.findByUid(UID).orElseThrow();

        assertThat(document.firestoreDocumentId()).isEqualTo(UID);
        assertThat(document.scoreBasis()).containsExactly(new ScoreBasisItemDocument(
                "GLUCOSE", "USED", 60, null, "MEDICAL_REPORT", "rep-1", LocalDate.parse("2026-06-20")));
        assertThat(document.attentionItems()).containsExactly(new AttentionItemDocument(
                "MEDICAL_REPORT", "BLOOD_GLUCOSE", 1, "rep-1", LocalDate.parse("2026-06-20")));
        assertThat(document.latestBiomarkers()).extracting("valueComparator")
                .containsExactly(ValueComparator.GT, ValueComparator.EQ);
        assertThat(document.scoreHistory()).containsExactly(
                new ScoreHistoryItemDocument(LocalDate.parse("2026-07-03"), 87, "REPOCARE_HS_V1"));
    }

    @Test
    void olderDocumentWithoutNewFieldsReadsWithEmptyListsAndNullComparators() {
        when(snapshot.exists()).thenReturn(true);
        Map<String, Object> data = olderDocumentData();
        Map<String, Object> olderHighlight = new HashMap<>(highlight("HGB", 14.2, null));
        olderHighlight.remove("valueComparator");
        data.put("latestBiomarkers", List.of(olderHighlight, highlight("ALT", 42.0, "SOMETHING_ELSE")));
        when(snapshot.getData()).thenReturn(data);

        HealthSummaryDocument document = repository.findByUid(UID).orElseThrow();

        assertThat(document.healthScore()).isEqualTo(82);
        assertThat(document.overallStatus()).isEqualTo("GOOD");
        assertThat(document.scoreBasis()).isEmpty();
        assertThat(document.attentionItems()).isEmpty();
        assertThat(document.scoreHistory()).isEmpty();
        assertThat(document.latestBiomarkers()).hasSize(2);
        assertThat(document.latestBiomarkers()).extracting("valueComparator").containsOnlyNulls();
        assertThat(document.lastUpdated()).isEqualTo(Instant.parse("2026-07-03T17:30:00Z"));
    }

    @Test
    void readFailureMapsToPersistenceException() {
        when(documentReference.get()).thenReturn(ApiFutures.immediateFailedFuture(new IllegalStateException("down")));

        assertThatThrownBy(() -> repository.findByUid(UID))
                .isInstanceOf(FirestorePersistenceException.class)
                .hasMessage("Failed to read health summary.");
    }

    private Map<String, Object> olderDocumentData() {
        Map<String, Object> data = new HashMap<>();
        data.put("uid", UID);
        data.put("healthScore", 82L);
        data.put("overallStatus", "GOOD");
        data.put("latestSummary", "Older summary.");
        data.put("lastUpdated", Timestamp.parseTimestamp("2026-07-03T17:30:00Z"));
        return data;
    }

    private Map<String, Object> highlight(String code, Double value, String comparator) {
        Map<String, Object> data = new HashMap<>();
        data.put("code", code);
        data.put("displayName", code);
        data.put("value", value);
        data.put("valueComparator", comparator);
        data.put("unit", "unit");
        data.put("flag", "NORMAL");
        data.put("sourceReportId", "rep-1");
        data.put("reportDate", "2026-06-20");
        return data;
    }
}
