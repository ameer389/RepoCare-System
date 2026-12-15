package com.repocare.backend.ai.healthdata;

import com.repocare.backend.ai.healthdata.HealthChatPeriod.Range;
import com.repocare.backend.glucose.analytics.GlucoseAnalyticsDtos.AnalyticsResponse;
import com.repocare.backend.glucose.analytics.GlucoseAnalyticsService;
import com.repocare.backend.glucose.analytics.GlucoseAnalyticsService.SourceMode;
import com.repocare.backend.glucose.analytics.GlucoseComparisonDtos.PeriodComparisonResponse;
import java.time.ZoneId;
import java.util.Optional;

/**
 * CGM glucose for chat through the existing {@link GlucoseAnalyticsService} only: its source selection (one source,
 * never combined), coverage and sufficiency rules and calculations are used unchanged. Nightscout and CareLink CSV
 * data only; laboratory glucose and Google Health glucose are never read here.
 */
public class GlucoseChatRetriever {

    private final GlucoseAnalyticsService analytics;
    private final ZoneId zone;

    public GlucoseChatRetriever(GlucoseAnalyticsService analytics, ZoneId zone) {
        this.analytics = analytics;
        this.zone = zone;
    }

    /** Explicit local dates and the existing analytics source selector. */
    public AnalyticsResponse analyze(String uid, Range range, SourceMode source) {
        return analytics.analyze(uid, new GlucoseAnalyticsService.Query(null, range.start(), range.end(), zone.getId(),
                source.name()));
    }

    /**
     * Period A against the equal period before it, from one common source. Empty when the analytics policy cannot
     * compare them: lengths other than 7, 14 or 30 days, unequal periods, or a period that has not ended yet.
     */
    public Optional<PeriodComparisonResponse> compare(String uid, Range a, SourceMode source) {
        Range b = HealthChatPeriod.previous(a);
        if (a.days() != b.days() || !GlucoseAnalyticsService.PRESETS.contains(a.days())) return Optional.empty();
        try {
            return Optional.of(analytics.compare(uid, new GlucoseAnalyticsService.CompareQuery(a.days(), a.start(),
                    b.start(), zone.getId(), source.name(), null)));
        } catch (GlucoseAnalyticsService.InvalidAnalyticsQueryException rejected) {
            return Optional.empty();
        }
    }
}
