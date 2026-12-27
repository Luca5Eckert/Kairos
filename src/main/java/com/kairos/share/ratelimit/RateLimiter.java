package com.kairos.share.ratelimit;

import java.time.Duration;

/** Counts the requests of each key. Another implementation can share the count between instances. */
public interface RateLimiter {

    /**
     * Uses one request of the key.
     *
     * @return zero when the request is accepted, or how long to wait for the next one
     */
    Duration tryAcquire(String key, RateLimitPolicy policy);
}
