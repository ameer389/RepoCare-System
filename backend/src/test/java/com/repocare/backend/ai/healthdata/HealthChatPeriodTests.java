package com.repocare.backend.ai.healthdata;

import static org.assertj.core.api.Assertions.assertThat;

import com.repocare.backend.ai.healthdata.HealthChatPeriod.Range;
import com.repocare.backend.ai.healthdata.HealthChatQuestion.Period;
import com.repocare.backend.ai.healthdata.HealthChatQuestion.PeriodKind;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;

/** Exact Asia/Riyadh dates; 2026-12-15 is a Tuesday, so the calendar week began on Sunday 2026-12-13. */
class HealthChatPeriodTests {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 15);
    private static final ZoneId RIYADH = ZoneId.of("Asia/Riyadh");

    private static Range resolve(PeriodKind kind, int days) {
        return HealthChatPeriod.resolve(new Period(kind, days, false, true), TODAY);
    }

    @Test
    void singleDaysAndLastNight() {
        assertThat(resolve(PeriodKind.TODAY, 1)).extracting(Range::start, Range::end).containsExactly(TODAY, TODAY);
        assertThat(resolve(PeriodKind.YESTERDAY, 1).start()).isEqualTo(LocalDate.of(2026, 12, 14));
        // Sleep is attributed to its wake-up date: last night's sleep ended today.
        assertThat(resolve(PeriodKind.LAST_NIGHT, 1).start()).isEqualTo(TODAY);
    }

    @Test
    void calendarWeeksRunSundayToSaturday() {
        Range thisWeek = resolve(PeriodKind.THIS_WEEK, 1);
        assertThat(thisWeek.start()).isEqualTo(LocalDate.of(2026, 12, 13));
        assertThat(thisWeek.end()).isEqualTo(TODAY);
        assertThat(thisWeek.days()).isEqualTo(3);
        Range lastWeek = resolve(PeriodKind.LAST_WEEK, 1);
        assertThat(lastWeek.start()).isEqualTo(LocalDate.of(2026, 12, 6));
        assertThat(lastWeek.end()).isEqualTo(LocalDate.of(2026, 12, 12));
        assertThat(HealthChatPeriod.previous(thisWeek)).isEqualTo(lastWeek);
        // On a Sunday, this week is only today.
        assertThat(HealthChatPeriod.resolve(new Period(PeriodKind.THIS_WEEK, 1, false, true), LocalDate.of(2026, 12, 13))
                .days()).isEqualTo(1);
    }

    @Test
    void rollingPeriodsIncludeTodayAndCompareWithTheEqualPeriodBefore() {
        Range seven = resolve(PeriodKind.ROLLING, 7);
        assertThat(seven.start()).isEqualTo(LocalDate.of(2026, 12, 9));
        assertThat(seven.end()).isEqualTo(TODAY);
        Range before = HealthChatPeriod.previous(seven);
        assertThat(before.start()).isEqualTo(LocalDate.of(2026, 12, 2));
        assertThat(before.end()).isEqualTo(LocalDate.of(2026, 12, 8));
        Range thirty = resolve(PeriodKind.ROLLING, 30);
        assertThat(thirty.start()).isEqualTo(LocalDate.of(2026, 11, 16));
        assertThat(HealthChatPeriod.previous(thirty).days()).isEqualTo(30);
    }

    @Test
    void instantsAreRiyadhMidnights() {
        Range today = resolve(PeriodKind.TODAY, 1);
        assertThat(today.from(RIYADH)).isEqualTo(Instant.parse("2026-12-14T21:00:00Z"));
        assertThat(today.to(RIYADH)).isEqualTo(Instant.parse("2026-12-15T21:00:00Z"));
    }
}
