package com.repocare.backend.firebase.repository;

import com.google.cloud.Timestamp;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import com.repocare.backend.firebase.FirestorePersistenceException;
import com.repocare.backend.firebase.document.AttentionItemDocument;
import com.repocare.backend.firebase.document.BiomarkerHighlightDocument;
import com.repocare.backend.firebase.document.ConnectedDeviceSummaryDocument;
import com.repocare.backend.firebase.document.HealthAlertSummaryDocument;
import com.repocare.backend.firebase.document.HealthSummaryDocument;
import com.repocare.backend.firebase.document.ScoreBasisItemDocument;
import com.repocare.backend.firebase.document.ScoreHistoryItemDocument;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import org.springframework.stereotype.Repository;
import org.springframework.util.StringUtils;

@Repository
public class FirestoreHealthSummaryWriteRepository implements HealthSummaryWriteRepository {

    private static final String COLLECTION_NAME = "healthSummary";

    private final Firestore firestore;

    public FirestoreHealthSummaryWriteRepository(Firestore firestore) {
        this.firestore = firestore;
    }

    @Override
    public void replace(HealthSummaryDocument document) {
        if (document == null || !StringUtils.hasText(document.uid())) {
            throw new IllegalArgumentException("Health summary document requires a uid.");
        }
        try {
            firestore.collection(COLLECTION_NAME)
                    .document(document.uid())
                    .set(toFirestoreData(document))
                    .get();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new FirestorePersistenceException("Interrupted while writing health summary.", exception);
        } catch (ExecutionException exception) {
            throw new FirestorePersistenceException("Failed to write health summary.", exception);
        }
    }

    @Override
    public HealthSummaryDocument replaceMergingScoreHistory(HealthSummaryDocument snapshot,
            UnaryOperator<List<ScoreHistoryItemDocument>> scoreHistoryUpdate) {
        if (snapshot == null || !StringUtils.hasText(snapshot.uid())) {
            throw new IllegalArgumentException("Health summary document requires a uid.");
        }
        try {
            return firestore.runTransaction(transaction -> {
                DocumentReference reference = firestore.collection(COLLECTION_NAME).document(snapshot.uid());
                DocumentSnapshot stored = transaction.get(reference).get();
                List<ScoreHistoryItemDocument> storedHistory = stored != null && stored.exists()
                        ? FirestoreHealthSummaryReadRepository.toScoreHistory(stored.get("scoreHistory"))
                        : List.of();
                HealthSummaryDocument written = withScoreHistory(snapshot, scoreHistoryUpdate.apply(storedHistory));
                transaction.set(reference, toFirestoreData(written));
                return written;
            }).get();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new FirestorePersistenceException("Interrupted while writing health summary.", exception);
        } catch (ExecutionException exception) {
            throw new FirestorePersistenceException("Failed to write health summary.", exception);
        }
    }

    private static HealthSummaryDocument withScoreHistory(HealthSummaryDocument document,
            List<ScoreHistoryItemDocument> scoreHistory) {
        return new HealthSummaryDocument(document.firestoreDocumentId(), document.uid(), document.healthScore(),
                document.scoreBasis(), document.overallStatus(), document.attentionItems(), document.latestSummary(),
                document.latestReportId(), document.latestReportDate(), document.latestBiomarkers(),
                document.activeAlerts(), document.connectedDevices(), document.lastSensorSync(), scoreHistory,
                document.lastUpdated());
    }

    private Map<String, Object> toFirestoreData(HealthSummaryDocument document) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("uid", document.uid());
        data.put("healthScore", document.healthScore());
        data.put("scoreBasis", toList(document.scoreBasis(), this::toScoreBasisData));
        data.put("overallStatus", document.overallStatus());
        data.put("attentionItems", toList(document.attentionItems(), this::toAttentionItemData));
        data.put("latestSummary", document.latestSummary());
        data.put("latestReportId", document.latestReportId());
        data.put("latestReportDate", toDateString(document.latestReportDate()));
        data.put("latestBiomarkers", toList(document.latestBiomarkers(), this::toBiomarkerHighlightData));
        data.put("activeAlerts", toList(document.activeAlerts(), this::toAlertSummaryData));
        data.put("connectedDevices", toList(document.connectedDevices(), this::toConnectedDeviceData));
        data.put("lastSensorSync", toTimestamp(document.lastSensorSync()));
        data.put("scoreHistory", toList(document.scoreHistory(), this::toScoreHistoryData));
        data.put("lastUpdated", toTimestamp(document.lastUpdated()));
        return data;
    }

    private Map<String, Object> toScoreBasisData(ScoreBasisItemDocument item) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("component", item.component());
        data.put("status", item.status());
        data.put("points", item.points());
        data.put("reason", item.reason());
        data.put("sourceType", item.sourceType());
        data.put("sourceReportId", item.sourceReportId());
        data.put("reportDate", toDateString(item.reportDate()));
        return data;
    }

    private Map<String, Object> toAttentionItemData(AttentionItemDocument item) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("type", item.type());
        data.put("panel", item.panel());
        data.put("count", item.count());
        data.put("sourceReportId", item.sourceReportId());
        data.put("reportDate", toDateString(item.reportDate()));
        return data;
    }

    private Map<String, Object> toBiomarkerHighlightData(BiomarkerHighlightDocument highlight) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("code", highlight.code());
        data.put("displayName", highlight.displayName());
        data.put("value", highlight.value());
        data.put("valueComparator", highlight.valueComparator() == null ? null : highlight.valueComparator().name());
        data.put("unit", highlight.unit());
        data.put("flag", highlight.flag());
        data.put("sourceReportId", highlight.sourceReportId());
        data.put("reportDate", toDateString(highlight.reportDate()));
        return data;
    }

    private Map<String, Object> toAlertSummaryData(HealthAlertSummaryDocument alert) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("alertId", alert.alertId());
        data.put("title", alert.title());
        data.put("message", alert.message());
        data.put("severity", alert.severity());
        data.put("sourceType", alert.sourceType());
        data.put("sourceId", alert.sourceId());
        return data;
    }

    private Map<String, Object> toConnectedDeviceData(ConnectedDeviceSummaryDocument device) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("deviceId", device.deviceId());
        data.put("deviceName", device.deviceName());
        data.put("lastSyncAt", toTimestamp(device.lastSyncAt()));
        data.put("status", device.status());
        return data;
    }

    private Map<String, Object> toScoreHistoryData(ScoreHistoryItemDocument item) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("date", toDateString(item.date()));
        data.put("score", item.score());
        data.put("scoreVersion", item.scoreVersion());
        return data;
    }

    private <T> List<Map<String, Object>> toList(List<T> items, Function<T, Map<String, Object>> mapper) {
        return items == null ? List.of() : items.stream().map(mapper).toList();
    }

    private String toDateString(LocalDate date) {
        return date == null ? null : date.toString();
    }

    private Timestamp toTimestamp(Instant instant) {
        return instant == null ? null : Timestamp.ofTimeSecondsAndNanos(instant.getEpochSecond(), instant.getNano());
    }
}
