package com.repocare.backend.ai.retrieval;

/**
 * No COMPLETED report of the user (newest first, bounded search) holds a value for the one biomarker a GENERAL
 * question asked about. The chat answers with a localized "not found in your reports" sentence; never a value.
 */
public final class RequestedResultNotFoundException extends RuntimeException {
    private final String canonicalCode;

    public RequestedResultNotFoundException(String canonicalCode) {
        super("Requested result not found in the user's reports.", null, false, false);
        this.canonicalCode = canonicalCode;
    }

    public String canonicalCode() { return canonicalCode; }
}
