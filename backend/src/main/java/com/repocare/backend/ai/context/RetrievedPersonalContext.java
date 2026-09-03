package com.repocare.backend.ai.context;

public record RetrievedPersonalContext(
        String contextType,
        String contextId,
        String label,
        PersonalContextStatus status,
        Object payload,
        String unavailableReason
) {

    public static RetrievedPersonalContext available(
            String contextType,
            String contextId,
            String label,
            Object payload
    ) {
        return new RetrievedPersonalContext(
                contextType,
                contextId,
                label,
                PersonalContextStatus.AVAILABLE,
                payload,
                null);
    }

    public static RetrievedPersonalContext unsupported(
            String contextType,
            String contextId,
            String label,
            String unavailableReason
    ) {
        return new RetrievedPersonalContext(
                contextType,
                contextId,
                label,
                PersonalContextStatus.UNSUPPORTED,
                null,
                unavailableReason);
    }
}
