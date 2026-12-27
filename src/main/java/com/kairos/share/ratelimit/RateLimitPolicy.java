package com.kairos.share.ratelimit;

import java.time.Duration;

/**
 * @param capacity requests accepted at once
 * @param period   time to recover the whole capacity, at a constant rate
 */
public record RateLimitPolicy(int capacity, Duration period) {

    public RateLimitPolicy {
        if (capacity <= 0) {
            throw new IllegalArgumentException("Rate limit capacity must be positive");
        }
        if (period == null || period.isNegative() || period.isZero()) {
            throw new IllegalArgumentException("Rate limit period must be positive");
        }
    }
}
