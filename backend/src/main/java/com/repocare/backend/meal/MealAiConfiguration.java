package com.repocare.backend.meal;

import com.repocare.backend.ai.VisionProvider;
import com.repocare.backend.ai.meal.MealAiAnalyzer;
import com.repocare.backend.ai.meal.ReviewedMealAiAnalyzer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/** The meal analyzers as beans, so Meal Analysis receives them injected instead of building them itself. */
@Configuration(proxyBeanMethods = false)
@Profile("!test")
class MealAiConfiguration {

    @Bean
    MealAiAnalyzer mealAiAnalyzer(VisionProvider visionProvider) {
        return new MealAiAnalyzer(visionProvider);
    }

    @Bean
    ReviewedMealAiAnalyzer reviewedMealAiAnalyzer(VisionProvider visionProvider, MealAiAnalyzer mealAiAnalyzer) {
        return new ReviewedMealAiAnalyzer(visionProvider, mealAiAnalyzer);
    }
}
