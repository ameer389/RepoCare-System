package com.repocare.backend.meal;

/** The user reached the meal analysis limit; maps to 429 with a Retry-After header. Carries no user data. */
final class MealRateLimitException extends RuntimeException {

    private final long retryAfterSeconds;

    MealRateLimitException(long retryAfterSeconds) {
        super("Meal analysis limit reached.");
        this.retryAfterSeconds = retryAfterSeconds;
    }

    long retryAfterSeconds() {
        return retryAfterSeconds;
    }
}
