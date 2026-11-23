package com.repocare.backend.sensor.medtronic;

import java.time.Duration;

/** A manual Medtronic sync was requested again too soon; CareLink limits request rates. */
public class MedtronicThrottledException extends RuntimeException {

    private final Duration retryAfter;

    public MedtronicThrottledException(Duration retryAfter) {
        super("Medtronic was synchronized moments ago. Please try again shortly.");
        this.retryAfter = retryAfter;
    }

    public Duration retryAfter() {
        return retryAfter;
    }
}
