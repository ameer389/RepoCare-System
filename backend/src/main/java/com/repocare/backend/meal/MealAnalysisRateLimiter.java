package com.repocare.backend.meal;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Per-user limit on meal analyses (MA-1): at most {@code perHour} in any rolling hour and {@code perDay} in any rolling
 * 24 hours. Called after request validation and before any AI call; a rejected request is not counted.
 *
 * <p>In memory: counts reset when the backend restarts, and each instance counts separately. This is correct only while
 * the backend runs as a single instance (the current Render setup). Moving to several instances needs a shared counter
 * (for example a Firestore document per user).
 */
@Component
class MealAnalysisRateLimiter {

    private static final Duration HOUR = Duration.ofHours(1);
    private static final Duration DAY = Duration.ofDays(1);
    private static final int SWEEP_THRESHOLD = 10_000;

    private final int perHour;
    private final int perDay;
    private final Clock clock;
    private final Map<String, Deque<Instant>> startsByUid = new ConcurrentHashMap<>();

    @Autowired
    MealAnalysisRateLimiter(
            @Value("${repocare.meal-analysis.rate-limit.per-hour:20}") int perHour,
            @Value("${repocare.meal-analysis.rate-limit.per-day:50}") int perDay
    ) {
        this(perHour, perDay, Clock.systemUTC());
    }

    MealAnalysisRateLimiter(int perHour, int perDay, Clock clock) {
        if (perHour < 1 || perDay < 1) {
            throw new IllegalArgumentException("Meal analysis rate limits must be at least 1.");
        }
        this.perHour = perHour;
        this.perDay = perDay;
        this.clock = clock;
    }

    /** Records one analysis for the user, or throws {@link MealRateLimitException} without recording it. */
    void acquire(String uid) {
        Instant now = clock.instant();
        if (startsByUid.size() > SWEEP_THRESHOLD) {
            sweep(now);
        }
        Deque<Instant> starts = startsByUid.computeIfAbsent(uid, ignored -> new ArrayDeque<>());
        synchronized (starts) {
            prune(starts, now);
            long retryAfterSeconds = 0;
            if (starts.size() >= perDay) {
                retryAfterSeconds = secondsUntil(starts.peekFirst().plus(DAY), now);
            }
            Instant hourStart = now.minus(HOUR);
            int inLastHour = 0;
            Instant oldestInHour = null;
            for (Instant start : starts) {
                if (start.isAfter(hourStart)) {
                    inLastHour++;
                    if (oldestInHour == null) {
                        oldestInHour = start;
                    }
                }
            }
            if (inLastHour >= perHour) {
                retryAfterSeconds = Math.max(retryAfterSeconds, secondsUntil(oldestInHour.plus(HOUR), now));
            }
            if (retryAfterSeconds > 0) {
                throw new MealRateLimitException(retryAfterSeconds);
            }
            starts.addLast(now);
        }
    }

    private static void prune(Deque<Instant> starts, Instant now) {
        Instant dayStart = now.minus(DAY);
        while (!starts.isEmpty() && !starts.peekFirst().isAfter(dayStart)) {
            starts.removeFirst();
        }
    }

    private void sweep(Instant now) {
        startsByUid.entrySet().removeIf(entry -> {
            synchronized (entry.getValue()) {
                prune(entry.getValue(), now);
                return entry.getValue().isEmpty();
            }
        });
    }

    private static long secondsUntil(Instant instant, Instant now) {
        long millis = Duration.between(now, instant).toMillis();
        return Math.max(1, (millis + 999) / 1000);
    }
}
