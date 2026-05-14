package com.repocare.backend.ai.prompting;

import com.repocare.backend.ai.models.AIContext;
import com.repocare.backend.ai.models.ProcessedHealthContext;
import org.springframework.stereotype.Component;

@Component
public class ContextBuilder {
    public AIContext buildContext(ProcessedHealthContext processedContext) {
        return new AIContext(processedContext.getUserId());
    }
}
