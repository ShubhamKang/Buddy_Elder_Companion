package com.buddy.eldercompanion.web;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class FixedWindowRateLimiterTest {

    /** A clock the test can move forward. */
    private static final class MutableClock extends java.time.Clock {
        private final AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-01-01T00:00:00Z"));

        void advance(Duration d) {
            now.updateAndGet(i -> i.plus(d));
        }

        @Override public java.time.ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public java.time.Clock withZone(java.time.ZoneId zone) { return this; }
        @Override public Instant instant() { return now.get(); }
    }

    private final MutableClock clock = new MutableClock();
    private final FixedWindowRateLimiter limiter = new FixedWindowRateLimiter(3, Duration.ofSeconds(60), clock);

    @Test
    void allowsUpToTheLimitThenRejects() {
        assertThat(limiter.tryAcquire("a").allowed()).isTrue();
        assertThat(limiter.tryAcquire("a").allowed()).isTrue();
        assertThat(limiter.tryAcquire("a").allowed()).isTrue();
        assertThat(limiter.tryAcquire("a").allowed()).isFalse();
    }

    @Test
    void reportsHowLongUntilTheWindowResets() {
        for (int i = 0; i < 3; i++) limiter.tryAcquire("a");
        clock.advance(Duration.ofSeconds(20));

        RateLimitDecision decision = limiter.tryAcquire("a");

        assertThat(decision.allowed()).isFalse();
        assertThat(decision.retryAfterSeconds()).isEqualTo(40);
    }

    @Test
    void allowsAgainOnceTheWindowHasPassed() {
        for (int i = 0; i < 4; i++) limiter.tryAcquire("a");
        clock.advance(Duration.ofSeconds(60));

        assertThat(limiter.tryAcquire("a").allowed()).isTrue();
    }

    @Test
    void tracksKeysIndependently() {
        for (int i = 0; i < 4; i++) limiter.tryAcquire("a");

        assertThat(limiter.tryAcquire("b").allowed()).isTrue();
    }

    @Test
    void dropsExpiredEntriesSoMemoryDoesNotGrowForever() {
        for (int i = 0; i < 100; i++) limiter.tryAcquire("client-" + i);
        assertThat(limiter.trackedKeys()).isEqualTo(100);

        clock.advance(Duration.ofSeconds(121));
        limiter.tryAcquire("fresh");

        assertThat(limiter.trackedKeys()).isEqualTo(1);
    }
}
