package com.repocare.backend.ai.retrieval;

/** Internal control signal for a semantic ambiguity that must not be guessed. */
public final class IntentClarificationRequiredException extends RuntimeException {

    public IntentClarificationRequiredException() {
        super("The medical retrieval intent requires clarification.");
    }
}
