package com.repocare.backend.glucose.meals;

import com.repocare.backend.firebase.repository.GlucoseRecordRepository;
import com.repocare.backend.firebase.repository.GlucoseSourceRepository;
import com.repocare.backend.glucose.ingest.CrossSourceReconciler;
import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Meal intelligence beans; registered only when {@code repocare.glucose.meals.enabled=true} (default off). */
@Configuration
@ConditionalOnProperty(prefix = "repocare.glucose.meals", name = "enabled", havingValue = "true")
class MealConfiguration {

    @Bean
    MealIntelligenceService mealIntelligenceService(MealStore store, GlucoseRecordRepository records,
            GlucoseSourceRepository sources, CrossSourceReconciler reconciler) {
        return new MealIntelligenceService(store, records, sources, reconciler, MealPolicy.DEFAULT,
                Clock.systemUTC());
    }
}
