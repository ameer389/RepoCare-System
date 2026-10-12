package com.repocare.backend.healthsummary.history;

import static org.assertj.core.api.Assertions.assertThat;

import com.repocare.backend.firebase.document.ScoreHistoryItemDocument;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class ScoreHistoryTests {

    private static final LocalDate TODAY = LocalDate.parse("2026-10-12");
    private static final String V1 = ScoreHistory.SCORE_VERSION;

    @Test
    void firstScoreAddsTodaysItem() {
        assertThat(ScoreHistory.update(null, TODAY, 87)).containsExactly(item(TODAY, 87, V1));
        assertThat(ScoreHistory.update(List.of(), TODAY, 87)).containsExactly(item(TODAY, 87, V1));
    }

    @Test
    void sameDayRecalculationReplacesTodaysItem() {
        List<ScoreHistoryItemDocument> previous = List.of(item(TODAY.minusDays(1), 80, V1), item(TODAY, 87, V1));

        assertThat(ScoreHistory.update(previous, TODAY, 90))
                .containsExactly(item(TODAY.minusDays(1), 80, V1), item(TODAY, 90, V1));
    }

    @Test
    void nullScoreRemovesTodayOnlyAndKeepsOlderDays() {
        List<ScoreHistoryItemDocument> previous = List.of(
                item(TODAY.minusDays(2), 70, V1), item(TODAY.minusDays(1), 80, V1), item(TODAY, 87, V1));

        assertThat(ScoreHistory.update(previous, TODAY, null))
                .containsExactly(item(TODAY.minusDays(2), 70, V1), item(TODAY.minusDays(1), 80, V1));
    }

    @Test
    void nullScoreWithoutTodaysItemLeavesHistoryUnchangedAndNeverStoresZero() {
        List<ScoreHistoryItemDocument> previous = List.of(item(TODAY.minusDays(1), 80, V1));

        List<ScoreHistoryItemDocument> history = ScoreHistory.update(previous, TODAY, null);

        assertThat(history).containsExactly(item(TODAY.minusDays(1), 80, V1));
        assertThat(history).extracting(ScoreHistoryItemDocument::score).doesNotContain(0);
    }

    @Test
    void realScoreOfZeroIsStored() {
        assertThat(ScoreHistory.update(List.of(), TODAY, 0)).containsExactly(item(TODAY, 0, V1));
    }

    @Test
    void ninetyFirstItemDropsTheOldest() {
        List<ScoreHistoryItemDocument> previous = new ArrayList<>();
        for (int daysAgo = 90; daysAgo >= 1; daysAgo--) {
            previous.add(item(TODAY.minusDays(daysAgo), 50 + daysAgo % 10, V1));
        }

        List<ScoreHistoryItemDocument> history = ScoreHistory.update(previous, TODAY, 88);

        assertThat(history).hasSize(ScoreHistory.MAX_ITEMS);
        assertThat(history.get(0).date()).isEqualTo(TODAY.minusDays(89));
        assertThat(history.get(history.size() - 1)).isEqualTo(item(TODAY, 88, V1));
        assertThat(history).extracting(ScoreHistoryItemDocument::date).doesNotContain(TODAY.minusDays(90));
    }

    @Test
    void itemsOfAnotherVersionAreKeptAndNeverReplaced() {
        List<ScoreHistoryItemDocument> previous = List.of(
                item(TODAY.minusDays(1), 75, "REPOCARE_HS_V0"),
                item(TODAY, 76, "REPOCARE_HS_V0"),
                item(TODAY, 87, V1));

        assertThat(ScoreHistory.update(previous, TODAY, 90)).containsExactly(
                item(TODAY.minusDays(1), 75, "REPOCARE_HS_V0"),
                item(TODAY, 76, "REPOCARE_HS_V0"),
                item(TODAY, 90, V1));
        assertThat(ScoreHistory.update(previous, TODAY, null)).containsExactly(
                item(TODAY.minusDays(1), 75, "REPOCARE_HS_V0"),
                item(TODAY, 76, "REPOCARE_HS_V0"));
    }

    @Test
    void storedItemsWithoutDateScoreOrVersionAreDropped() {
        List<ScoreHistoryItemDocument> previous = List.of(
                item(null, 80, V1),
                item(TODAY.minusDays(2), null, V1),
                item(TODAY.minusDays(1), 81, null),
                item(TODAY.minusDays(3), 82, V1));

        assertThat(ScoreHistory.update(previous, TODAY, 90))
                .containsExactly(item(TODAY.minusDays(3), 82, V1), item(TODAY, 90, V1));
    }

    private static ScoreHistoryItemDocument item(LocalDate date, Integer score, String version) {
        return new ScoreHistoryItemDocument(date, score, version);
    }
}
