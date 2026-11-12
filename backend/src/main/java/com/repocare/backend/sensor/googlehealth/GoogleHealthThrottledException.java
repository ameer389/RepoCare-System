package com.repocare.backend.sensor.googlehealth;

import java.time.Duration;

/** A manual sync was requested again too soon. */
public class GoogleHealthThrottledException extends RuntimeException {

    private final Duration retryAfter;

    public GoogleHealthThrottledException(Duration retryAfter) {
        super("Google Health was synchronized recently. Please try again shortly.");
        this.retryAfter = retryAfter;
    }

    public Duration retryAfter() {
        return retryAfter;
    }
}
