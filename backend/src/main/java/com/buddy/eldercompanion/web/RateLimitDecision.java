package com.buddy.eldercompanion.web;

/**
 * Outcome of a rate-limit check.
 *
 * @param allowed           whether the request may proceed
 * @param retryAfterSeconds seconds until the current window ends (0 when allowed)
 */
public record RateLimitDecision(boolean allowed, long retryAfterSeconds) {

    static RateLimitDecision permit() {
        return new RateLimitDecision(true, 0);
    }

    static RateLimitDecision reject(long retryAfterSeconds) {
        return new RateLimitDecision(false, retryAfterSeconds);
    }
}
