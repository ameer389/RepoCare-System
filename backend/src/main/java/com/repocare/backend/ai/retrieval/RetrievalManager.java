package com.repocare.backend.ai.retrieval;

import com.repocare.backend.ai.models.ProcessedHealthContext;
import org.springframework.stereotype.Component;

@Component
public class RetrievalManager {
    public ProcessedHealthContext retrieveProcessedContext(String userId) {
        return new ProcessedHealthContext(userId);
    }
}
