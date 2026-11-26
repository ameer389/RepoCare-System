package com.repocare.backend.firebase.repository;

import com.repocare.backend.firebase.document.HealthSummaryDocument;
import com.repocare.backend.firebase.document.ScoreHistoryItemDocument;
import java.util.List;
import java.util.function.UnaryOperator;

public interface HealthSummaryWriteRepository {

    /**
     * Replaces the whole Health Summary document of {@code document.uid()} in one write.
     * Fields missing from the new snapshot are removed; nothing is merged.
     */
    void replace(HealthSummaryDocument document);

    /**
     * Replaces the whole Health Summary document of {@code snapshot.uid()} inside one Firestore transaction. The
     * snapshot's own {@code scoreHistory} is ignored: the stored history is read inside the transaction, passed to
     * {@code scoreHistoryUpdate}, and the result is written with the rest of the snapshot. Two rebuilds on either side
     * of Riyadh midnight therefore keep both days' items (review finding HS-2).
     *
     * @return the document as written
     */
    HealthSummaryDocument replaceMergingScoreHistory(HealthSummaryDocument snapshot,
            UnaryOperator<List<ScoreHistoryItemDocument>> scoreHistoryUpdate);
}
