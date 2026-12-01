package com.repocare.backend.firebase;

/**
 * A Firestore call did not finish within its deadline. The operation may still complete remotely, so it is only
 * raised for operations that are safe to retry (idempotent merges, compare-and-set checkpoints).
 */
public class FirestoreTimeoutException extends FirestorePersistenceException {

    public FirestoreTimeoutException(String message, Throwable cause) {
        super(message, cause);
    }
}
