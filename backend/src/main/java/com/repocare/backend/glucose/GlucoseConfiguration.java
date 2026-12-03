package com.repocare.backend.glucose;

import com.repocare.backend.firebase.repository.GlucoseRecordRepository;
import com.repocare.backend.firebase.repository.GlucoseSourceRepository;
import com.repocare.backend.glucose.analytics.AnalyticsPolicy;
import com.repocare.backend.glucose.analytics.GlucoseAnalyticsService;
import com.repocare.backend.glucose.history.GlucoseHistoryService;
import com.repocare.backend.glucose.ingest.CrossSourceReconciler;
import com.repocare.backend.glucose.ingest.GlucoseIngestionService;
import com.repocare.backend.glucose.normalize.GlucoseNormalizer;
import com.repocare.backend.glucose.normalize.GlucoseValidationProperties;
import com.repocare.backend.glucose.normalize.TreatmentNormalizer;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Wires the provider-independent Glucose Intelligence foundation (Phase 2) its read-only history (Phase 4) and analytics (Phase 5). It
 * adds no scheduler or network client: nothing is written until a provider adapter (Nightscout sync, CareLink CSV
 * import) calls {@link GlucoseIngestionService}.
 */
@Configuration
class GlucoseConfiguration {

    @Bean
    GlucoseNormalizer glucoseNormalizer(GlucoseValidationProperties properties) {
        return new GlucoseNormalizer(properties);
    }

    @Bean
    TreatmentNormalizer treatmentNormalizer(GlucoseValidationProperties properties) {
        return new TreatmentNormalizer(properties);
    }

    @Bean
    GlucoseIngestionService glucoseIngestionService(GlucoseNormalizer glucoseNormalizer,
            TreatmentNormalizer treatmentNormalizer, GlucoseRecordRepository records, GlucoseSourceRepository sources) {
        return new GlucoseIngestionService(glucoseNormalizer, treatmentNormalizer, records, sources,
                Clock.systemUTC());
    }

    @Bean
    CrossSourceReconciler crossSourceReconciler() {
        return new CrossSourceReconciler(CrossSourceReconciler.Policy.DEFAULT);
    }

    /** Read-only, source-aware history for Glucose Insights (Phase 4). */
    @Bean
    GlucoseHistoryService glucoseHistoryService(GlucoseRecordRepository records, GlucoseSourceRepository sources,
            CrossSourceReconciler reconciler) {
        return new GlucoseHistoryService(records, sources, reconciler, Clock.systemUTC());
    }

    /** Deterministic, on-demand glucose analytics (Phase 5). Read-only. */
    @Bean
    GlucoseAnalyticsService glucoseAnalyticsService(GlucoseRecordRepository records,
            GlucoseSourceRepository sources) {
        return new GlucoseAnalyticsService(records, sources, AnalyticsPolicy.DEFAULT, Clock.systemUTC());
    }
}
