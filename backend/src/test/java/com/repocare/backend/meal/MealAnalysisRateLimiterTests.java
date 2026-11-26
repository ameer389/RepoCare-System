package com.repocare.backend.meal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

/** MA-1: 20 per rolling hour and 50 per rolling day per user by default; rejected calls are not counted. */
class MealAnalysisRateLimiterTests {

    private final MutableClock clock = new MutableClock(Instant.parse("2026-11-26T08:00:00Z"));
    private final MealAnalysisRateLimiter limiter = new MealAnalysisRateLimiter(20, 50, clock);

    @Test
    void twentyFirstAnalysisInAnHourIsRejectedUntilTheOldestLeavesTheWindow() {
        for (int i = 0; i < 20; i++) {
            limiter.acquire("uid");
            clock.advance(Duration.ofMinutes(1));
        }
        // now = 08:20; the first analysis (08:00) leaves the hour window at 09:00.
        assertThatThrownBy(() -> limiter.acquire("uid"))
                .isInstanceOfSatisfying(MealRateLimitException.class,
                        exception -> assertThat(exception.retryAfterSeconds()).isEqualTo(40 * 60));

        clock.advance(Duration.ofMinutes(40));
        assertThatCode(() -> limiter.acquire("uid")).doesNotThrowAnyException();
    }

    @Test
    void fiftyFirstAnalysisInADayIsRejectedEvenWhenTheHourHasRoom() {
        for (int i = 0; i < 50; i++) {
            limiter.acquire("uid");
            clock.advance(Duration.ofMinutes(20));
        }
        // 50 analyses, at most 3 in any hour; now = 08:00 + 1000 min. The first leaves the day window at 08:00 + 1 day.
        assertThatThrownBy(() -> limiter.acquire("uid"))
                .isInstanceOfSatisfying(MealRateLimitException.class,
                        exception -> assertThat(exception.retryAfterSeconds()).isEqualTo((1440 - 1000) * 60));

        clock.advance(Duration.ofMinutes(440));
        assertThatCode(() -> limiter.acquire("uid")).doesNotThrowAnyException();
    }

    @Test
    void rejectedRequestsAreNotCountedAndUsersAreIndependent() {
        MealAnalysisRateLimiter small = new MealAnalysisRateLimiter(1, 50, clock);
        small.acquire("uid");
        for (int i = 0; i < 5; i++) {
            assertThatThrownBy(() -> small.acquire("uid")).isInstanceOf(MealRateLimitException.class);
        }
        assertThatCode(() -> small.acquire("other-uid")).doesNotThrowAnyException();

        clock.advance(Duration.ofHours(1).plusSeconds(1));
        assertThatCode(() -> small.acquire("uid")).doesNotThrowAnyException();
    }

    @Test
    void limitsBelowOneAreAConfigurationError() {
        assertThatThrownBy(() -> new MealAnalysisRateLimiter(0, 50, clock)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new MealAnalysisRateLimiter(20, 0, clock)).isInstanceOf(IllegalArgumentException.class);
    }

    static final class MutableClock extends Clock {

        private Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
