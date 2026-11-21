package com.repocare.backend.ai.retrieval;

import com.repocare.backend.ai.context.RetrievedPersonalContext;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoKnowledgeSearchResult;
import java.util.List;

public record RetrievalResult(
        RetrievalMode mode,
        List<RetrievedPersonalContext> personalContexts,
        List<MayoKnowledgeSearchResult> mayoKnowledge,
        ResponseQuestionDecision questionDecision
) {

    public RetrievalResult(RetrievalMode mode, List<RetrievedPersonalContext> personalContexts,
            List<MayoKnowledgeSearchResult> mayoKnowledge) {
        this(mode, personalContexts, mayoKnowledge, null);
    }

    public RetrievalResult {
        if (mode == null || personalContexts == null || mayoKnowledge == null) {
            throw new IllegalArgumentException("Retrieval mode and context lists are required.");
        }
        personalContexts = List.copyOf(personalContexts);
        mayoKnowledge = List.copyOf(mayoKnowledge);
        boolean requiresPersonal = mode == RetrievalMode.PERSONAL_ONLY || mode == RetrievalMode.HYBRID;
        if (requiresPersonal == personalContexts.isEmpty()) {
            throw new IllegalArgumentException(mode + (requiresPersonal
                    ? " requires personal context." : " must not contain personal context."));
        }
        if ((mode == RetrievalMode.NONE || mode == RetrievalMode.PERSONAL_ONLY) && !mayoKnowledge.isEmpty()) {
            throw new IllegalArgumentException(mode + " must not contain Mayo knowledge.");
        }
    }
}
