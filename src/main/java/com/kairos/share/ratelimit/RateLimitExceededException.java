package com.kairos.share.ratelimit;

import java.time.Duration;

public class RateLimitExceededException extends RuntimeException {

    private final Duration retryAfter;

    public RateLimitExceededException(Duration retryAfter) {
        super("Too many requests. Try again later");
        this.retryAfter = retryAfter;
    }

    /** Whole seconds, rounded up so the next request is not rejected again. */
    public long retryAfterSeconds() {
        return retryAfter.plusSeconds(1).minusNanos(1).toSeconds();
    }
}
