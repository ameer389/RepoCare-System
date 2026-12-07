package com.repocare.backend.ai.retrieval;

public interface RetrievalManager {

    RetrievalResult retrieve(RetrievalRequest request);

    /**
     * E4: semanticIntent=false when the follow-up intent call was already made for this message (at most one intent
     * call per message); the retrieval then routes deterministically, exactly as with intent understanding off.
     */
    default RetrievalResult retrieve(RetrievalRequest request, boolean semanticIntent) {
        return retrieve(request);
    }

    /** E4: whether intent understanding is enabled; when false no follow-up activation check runs at all. */
    default boolean intentEnabled() {
        return false;
    }

    /** E4: the optional model reading of an uncertain follow-up; none unless intent understanding is enabled. */
    default FollowUpIntent.Result interpretFollowUp(FollowUpIntent.Request request) {
        return FollowUpIntent.Result.notAttempted();
    }
}
