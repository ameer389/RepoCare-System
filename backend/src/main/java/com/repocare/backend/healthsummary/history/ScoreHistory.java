package com.repocare.backend.healthsummary.history;

import com.repocare.backend.firebase.document.ScoreHistoryItemDocument;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Bounded daily Heart Health Score history (shared/domain/health-summary.md, Health Score History).
 *
 * <p>Versions are never mixed: only the current version's item for today is replaced or removed. Items of another
 * score version are kept unchanged until they fall out of the latest {@link #MAX_ITEMS} items, so one date may hold
 * one item per version. Consumers compare only items with the same {@code scoreVersion}.
 */
public final class ScoreHistory {

    public static final String SCORE_VERSION = "REPOCARE_HS_V1";
    public static final int MAX_ITEMS = 90;

    /** date ASC, then scoreVersion: the oldest items come first and are dropped first. */
    private static final Comparator<ScoreHistoryItemDocument> ORDER = Comparator
            .comparing(ScoreHistoryItemDocument::date)
            .thenComparing(ScoreHistoryItemDocument::scoreVersion);

    private ScoreHistory() {
    }

    /**
     * The history after today's computation. {@code today} is the Asia/Riyadh date. A null {@code healthScore}
     * removes today's item for the current version and keeps older days; 0 is never stored as a substitute.
     * Stored items without a date, score, or version are not valid points and are dropped.
     */
    public static List<ScoreHistoryItemDocument> update(List<ScoreHistoryItemDocument> previous, LocalDate today,
            Integer healthScore) {
        List<ScoreHistoryItemDocument> items = new ArrayList<>();
        for (ScoreHistoryItemDocument item : previous == null ? List.<ScoreHistoryItemDocument>of() : previous) {
            if (valid(item) && !(today.equals(item.date()) && SCORE_VERSION.equals(item.scoreVersion()))) {
                items.add(item);
            }
        }
        if (healthScore != null) {
            items.add(new ScoreHistoryItemDocument(today, healthScore, SCORE_VERSION));
        }
        items.sort(ORDER);
        return List.copyOf(items.subList(Math.max(0, items.size() - MAX_ITEMS), items.size()));
    }

    private static boolean valid(ScoreHistoryItemDocument item) {
        return item != null && item.date() != null && item.score() != null && item.scoreVersion() != null;
    }
}
