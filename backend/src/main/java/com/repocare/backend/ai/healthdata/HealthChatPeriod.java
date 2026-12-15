package com.repocare.backend.ai.healthdata;

import com.repocare.backend.ai.healthdata.HealthChatQuestion.Period;
import com.repocare.backend.ai.healthdata.HealthChatQuestion.PeriodKind;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;

/**
 * Exact local dates of a requested period (Asia/Riyadh for the prototype). Calendar weeks run Sunday to Saturday (the
 * Saudi week); "this week" ends today. Rolling periods end today and include it. Sleep is attributed to its wake-up
 * date, so LAST_NIGHT is today's date and YESTERDAY is the sleep that ended yesterday.
 */
public final class HealthChatPeriod {

    /** Inclusive local dates. */
    public record Range(PeriodKind kind, LocalDate start, LocalDate end) {
        public int days() { return (int) ChronoUnit.DAYS.between(start, end) + 1; }

        public Instant from(ZoneId zone) { return start.atStartOfDay(zone).toInstant(); }

        /** Exclusive end: the start of the day after {@code end}. */
        public Instant to(ZoneId zone) { return end.plusDays(1).atStartOfDay(zone).toInstant(); }

        public boolean includes(LocalDate date) { return !date.isBefore(start) && !date.isAfter(end); }
    }

    private HealthChatPeriod() {
    }

    public static Range resolve(Period period, LocalDate today) {
        return switch (period.kind()) {
            case TODAY, LAST_NIGHT -> new Range(period.kind(), today, today);
            case YESTERDAY -> new Range(period.kind(), today.minusDays(1), today.minusDays(1));
            case THIS_WEEK -> new Range(period.kind(), weekStart(today), today);
            case LAST_WEEK -> new Range(period.kind(), weekStart(today).minusDays(7), weekStart(today).minusDays(1));
            case ROLLING -> new Range(period.kind(), today.minusDays(period.days() - 1L), today);
        };
    }

    /**
     * The period a comparison is made against: the day (or night) before, the previous calendar week, or the equal
     * rolling period immediately before.
     */
    public static Range previous(Range range) {
        return switch (range.kind()) {
            case TODAY, YESTERDAY, LAST_NIGHT -> new Range(range.kind(), range.start().minusDays(1),
                    range.start().minusDays(1));
            case THIS_WEEK -> new Range(PeriodKind.LAST_WEEK, range.start().minusDays(7), range.start().minusDays(1));
            case LAST_WEEK -> new Range(PeriodKind.LAST_WEEK, range.start().minusDays(7), range.start().minusDays(1));
            case ROLLING -> new Range(PeriodKind.ROLLING, range.start().minusDays(range.days()),
                    range.start().minusDays(1));
        };
    }

    static LocalDate weekStart(LocalDate date) {
        return date.with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY));
    }
}
