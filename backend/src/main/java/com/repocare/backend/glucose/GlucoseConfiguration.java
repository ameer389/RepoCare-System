package com.repocare.backend.glucose;

import com.repocare.backend.firebase.repository.GlucoseRecordRepository;
import com.repocare.backend.firebase.repository.GlucoseSourceRepository;
import com.repocare.backend.glucose.ingest.CrossSourceReconciler;
import com.repocare.backend.glucose.ingest.GlucoseIngestionService;
import com.repocare.backend.glucose.normalize.GlucoseNormalizer;
import com.repocare.backend.glucose.normalize.GlucoseValidationProperties;
import com.repocare.backend.glucose.normalize.TreatmentNormalizer;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Wires the provider-independent Glucose Intelligence foundation (Phase 2). It adds no endpoint, scheduler or network
 * client: nothing runs until a provider adapter (Phase 3) calls {@link GlucoseIngestionService}.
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
}
