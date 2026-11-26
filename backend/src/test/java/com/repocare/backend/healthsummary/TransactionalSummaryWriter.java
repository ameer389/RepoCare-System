package com.repocare.backend.healthsummary;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.repocare.backend.firebase.document.HealthSummaryDocument;
import com.repocare.backend.firebase.document.ScoreHistoryItemDocument;
import com.repocare.backend.firebase.repository.HealthSummaryWriteRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;

/**
 * Simulates {@link HealthSummaryWriteRepository#replaceMergingScoreHistory} on a mock: the history update is applied
 * to {@link #stored} (the history "inside the transaction"), and the written document becomes the stored one.
 */
final class TransactionalSummaryWriter {

    final List<HealthSummaryDocument> written = new ArrayList<>();
    List<ScoreHistoryItemDocument> stored = List.of();

    @SuppressWarnings("unchecked")
    static TransactionalSummaryWriter stub(HealthSummaryWriteRepository writer) {
        TransactionalSummaryWriter simulation = new TransactionalSummaryWriter();
        when(writer.replaceMergingScoreHistory(any(), any())).thenAnswer(invocation -> {
            HealthSummaryDocument snapshot = invocation.getArgument(0);
            UnaryOperator<List<ScoreHistoryItemDocument>> update = invocation.getArgument(1);
            HealthSummaryDocument document = new HealthSummaryDocument(snapshot.firestoreDocumentId(), snapshot.uid(),
                    snapshot.healthScore(), snapshot.scoreBasis(), snapshot.overallStatus(),
                    snapshot.attentionItems(), snapshot.latestSummary(), snapshot.latestReportId(),
                    snapshot.latestReportDate(), snapshot.latestBiomarkers(), snapshot.activeAlerts(),
                    snapshot.connectedDevices(), snapshot.lastSensorSync(), update.apply(simulation.stored),
                    snapshot.lastUpdated());
            simulation.stored = document.scoreHistory();
            simulation.written.add(document);
            return document;
        });
        return simulation;
    }
}
