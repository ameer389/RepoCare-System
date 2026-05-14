package com.repocare.backend.ai.orchestration;

import com.repocare.backend.ai.insights.InsightGenerator;
import com.repocare.backend.ai.models.AIContext;
import com.repocare.backend.ai.models.AIInsight;
import com.repocare.backend.ai.prompting.ContextBuilder;
import com.repocare.backend.ai.prompting.PromptBuilder;
import com.repocare.backend.ai.recommendations.RecommendationEngine;
import com.repocare.backend.ai.retrieval.RetrievalManager;
import com.repocare.backend.ai.validation.AIResponseValidator;
import org.springframework.stereotype.Service;

@Service
public class AIOrchestrator {
    private final RetrievalManager retrievalManager;
    private final ContextBuilder contextBuilder;
    private final PromptBuilder promptBuilder;
    private final InsightGenerator insightGenerator;
    private final RecommendationEngine recommendationEngine;
    private final AIResponseValidator responseValidator;

    public AIOrchestrator(
            RetrievalManager retrievalManager,
            ContextBuilder contextBuilder,
            PromptBuilder promptBuilder,
            InsightGenerator insightGenerator,
            RecommendationEngine recommendationEngine,
            AIResponseValidator responseValidator
    ) {
        this.retrievalManager = retrievalManager;
        this.contextBuilder = contextBuilder;
        this.promptBuilder = promptBuilder;
        this.insightGenerator = insightGenerator;
        this.recommendationEngine = recommendationEngine;
        this.responseValidator = responseValidator;
    }

    public AIInsight generateInsight(String userId) {
        AIContext context = contextBuilder.buildContext(retrievalManager.retrieveProcessedContext(userId));
        String prompt = promptBuilder.buildInsightPrompt(context);
        AIInsight insight = insightGenerator.generate(prompt);
        recommendationEngine.attachRecommendations(insight, context);
        responseValidator.validate(insight);
        return insight;
    }
}
