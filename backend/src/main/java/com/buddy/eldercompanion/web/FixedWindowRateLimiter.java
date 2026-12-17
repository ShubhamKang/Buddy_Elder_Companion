package com.buddy.eldercompanion.web;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

/**
 * In-memory fixed-window rate limiter: at most {@code maxRequests} per key in
 * each {@code window}. State lives in this JVM, so with several application
 * instances each one enforces the limit on its own.
 * <p>
 * Expired entries are dropped at most once per window, so memory stays bounded
 * by the number of distinct keys seen in the last one or two windows.
 */
public class FixedWindowRateLimiter {

    private record Window(Instant end, int count) {
    }

    private final int maxRequests;
    private final Duration window;
    private final Clock clock;
    private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();
    private final AtomicReference<Instant> nextSweep;

    public FixedWindowRateLimiter(int maxRequests, Duration window, Clock clock) {
        if (maxRequests < 1) {
            throw new IllegalArgumentException("maxRequests must be at least 1");
        }
        if (window.isZero() || window.isNegative()) {
            throw new IllegalArgumentException("window must be positive");
        }
        this.maxRequests = maxRequests;
        this.window = window;
        this.clock = clock;
        this.nextSweep = new AtomicReference<>(clock.instant().plus(window));
    }

    /** Counts one request for {@code key} and says whether it is within the limit. */
    public RateLimitDecision tryAcquire(String key) {
        Instant now = clock.instant();
        sweepIfDue(now);

        Window updated = windows.compute(key, (k, current) -> {
            if (current == null || !now.isBefore(current.end())) {
                return new Window(now.plus(window), 1);
            }
            // Stop counting once over the limit so the counter cannot overflow.
            return current.count() > maxRequests ? current : new Window(current.end(), current.count() + 1);
        });

        if (updated.count() <= maxRequests) {
            return RateLimitDecision.permit();
        }
        long remainingMillis = Duration.between(now, updated.end()).toMillis();
        return RateLimitDecision.reject(Math.max(1, (remainingMillis + 999) / 1000));
    }

    /** Number of keys currently tracked (exposed for tests). */
    int trackedKeys() {
        return windows.size();
    }

    private void sweepIfDue(Instant now) {
        Instant due = nextSweep.get();
        if (now.isBefore(due) || !nextSweep.compareAndSet(due, now.plus(window))) {
            return;
        }
        windows.entrySet().removeIf(e -> !now.isBefore(e.getValue().end()));
    }
}
