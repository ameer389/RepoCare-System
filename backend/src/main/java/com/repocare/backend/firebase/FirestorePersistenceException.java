package com.repocare.backend.firebase;

public class FirestorePersistenceException extends RuntimeException {

    public FirestorePersistenceException(String message) {
        super(message);
    }

    public FirestorePersistenceException(String message, Throwable cause) {
        super(message, cause);
    }
}
