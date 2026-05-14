package com.repocare.backend.ai.prompting;

import com.repocare.backend.ai.models.AIContext;
import org.springframework.stereotype.Component;

@Component
public class PromptBuilder {
    public String buildInsightPrompt(AIContext context) {
        return "Generate safe educational health insights for user context " + context.getUserId();
    }
}
