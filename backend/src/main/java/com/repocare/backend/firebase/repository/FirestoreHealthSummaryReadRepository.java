package com.repocare.backend.firebase.repository;

import static com.repocare.backend.firebase.repository.FirestoreDocumentMapper.toDouble;
import static com.repocare.backend.firebase.repository.FirestoreDocumentMapper.toInstant;
import static com.repocare.backend.firebase.repository.FirestoreDocumentMapper.toInteger;
import static com.repocare.backend.firebase.repository.FirestoreDocumentMapper.toLocalDate;
import static com.repocare.backend.firebase.repository.FirestoreDocumentMapper.toMapList;
import static com.repocare.backend.firebase.repository.FirestoreDocumentMapper.toStringValue;

import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import com.repocare.backend.firebase.FirestorePersistenceException;
import com.repocare.backend.firebase.document.BiomarkerHighlightDocument;
import com.repocare.backend.firebase.document.ConnectedDeviceSummaryDocument;
import com.repocare.backend.firebase.document.HealthAlertSummaryDocument;
import com.repocare.backend.firebase.document.HealthSummaryDocument;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import org.springframework.stereotype.Repository;

@Repository
public class FirestoreHealthSummaryReadRepository implements HealthSummaryReadRepository {

    private static final String COLLECTION_NAME = "healthSummary";

    private final Firestore firestore;

    public FirestoreHealthSummaryReadRepository(Firestore firestore) {
        this.firestore = firestore;
    }

    @Override
    public Optional<HealthSummaryDocument> findByUid(String uid) {
        try {
            return firestore.collection(COLLECTION_NAME)
                    .whereEqualTo("uid", uid)
                    .limit(1)
                    .get()
                    .get()
                    .getDocuments()
                    .stream()
                    .map(this::toDocument)
                    .findFirst();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new FirestorePersistenceException("Interrupted while reading health summary.", exception);
        } catch (ExecutionException exception) {
            throw new FirestorePersistenceException("Failed to read health summary.", exception);
        }
    }

    private HealthSummaryDocument toDocument(DocumentSnapshot snapshot) {
        Map<String, Object> data = snapshot.getData();
        if (data == null) {
            throw new FirestorePersistenceException("Health summary document data is empty.");
        }
        return new HealthSummaryDocument(
                snapshot.getId(),
                toStringValue(data.get("uid")),
                toInteger(data.get("healthScore")),
                toStringValue(data.get("overallStatus")),
                toStringValue(data.get("latestSummary")),
                toStringValue(data.get("latestReportId")),
                toLocalDate(data.get("latestReportDate")),
                toBiomarkerHighlights(data.get("latestBiomarkers")),
                toAlertSummaries(data.get("activeAlerts")),
                toConnectedDeviceSummaries(data.get("connectedDevices")),
                toInstant(data.get("lastSensorSync")),
                toInstant(data.get("lastUpdated")));
    }

    private List<BiomarkerHighlightDocument> toBiomarkerHighlights(Object value) {
        return toMapList(value).stream()
                .map(data -> new BiomarkerHighlightDocument(
                        toStringValue(data.get("code")),
                        toStringValue(data.get("displayName")),
                        toDouble(data.get("value")),
                        toStringValue(data.get("unit")),
                        toStringValue(data.get("flag")),
                        toStringValue(data.get("sourceReportId")),
                        toLocalDate(data.get("reportDate"))))
                .toList();
    }

    private List<HealthAlertSummaryDocument> toAlertSummaries(Object value) {
        return toMapList(value).stream()
                .map(data -> new HealthAlertSummaryDocument(
                        toStringValue(data.get("alertId")),
                        toStringValue(data.get("title")),
                        toStringValue(data.get("message")),
                        toStringValue(data.get("severity")),
                        toStringValue(data.get("sourceType")),
                        toStringValue(data.get("sourceId"))))
                .toList();
    }

    private List<ConnectedDeviceSummaryDocument> toConnectedDeviceSummaries(Object value) {
        return toMapList(value).stream()
                .map(data -> new ConnectedDeviceSummaryDocument(
                        toStringValue(data.get("deviceId")),
                        toStringValue(data.get("deviceName")),
                        toInstant(data.get("lastSyncAt")),
                        toStringValue(data.get("status"))))
                .toList();
    }
}
