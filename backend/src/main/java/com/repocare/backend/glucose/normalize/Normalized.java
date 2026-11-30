package com.repocare.backend.glucose.normalize;

import java.util.Objects;

/** The result of normalizing one source record: a canonical record, or the reason it was rejected. */
public record Normalized<T>(T value, RejectionReason rejection) {

    public Normalized {
        if ((value == null) == (rejection == null)) {
            throw new IllegalArgumentException("Exactly one of value and rejection must be set.");
        }
    }

    public static <T> Normalized<T> accepted(T value) {
        return new Normalized<>(Objects.requireNonNull(value), null);
    }

    public static <T> Normalized<T> rejected(RejectionReason reason) {
        return new Normalized<>(null, Objects.requireNonNull(reason));
    }

    public boolean isAccepted() {
        return value != null;
    }
}
