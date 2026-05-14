package com.repocare.backend.ai.recommendations;

import com.repocare.backend.ai.models.AIContext;
import com.repocare.backend.ai.models.AIInsight;
import org.springframework.stereotype.Component;

@Component
public class RecommendationEngine {
    public void attachRecommendations(AIInsight insight, AIContext context) {
        insight.setRecommendationSummary("Recommendation placeholder for educational follow-up.");
    }
}
