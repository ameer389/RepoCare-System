package com.repocare.backend.ai.insights;

import com.repocare.backend.ai.models.AIInsight;
import org.springframework.stereotype.Component;

@Component
public class InsightGenerator {
    public AIInsight generate(String prompt) {
        return new AIInsight("Insight generation placeholder.", 0.0);
    }
}
