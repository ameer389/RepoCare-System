package com.repocare.backend.ai.validation;

import com.repocare.backend.ai.models.AIInsight;
import org.springframework.stereotype.Component;

@Component
public class AIResponseValidator {
    public void validate(AIInsight insight) {
        if (insight == null) {
            throw new IllegalArgumentException("AI insight cannot be null.");
        }
    }
}
