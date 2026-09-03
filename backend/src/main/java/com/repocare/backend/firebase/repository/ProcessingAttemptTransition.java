package com.repocare.backend.firebase.repository;

public record ProcessingAttemptTransition(
        Status status,
        Integer processingAttempt
) {

    public enum Status {
        STARTED,
        NOT_FOUND,
        INVALID_STATE
    }
}
