package com.kairos.share.ratelimit;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongSupplier;

/** Token bucket kept in memory, so each instance has its own count and a restart clears it. */
public class InMemoryRateLimiter implements RateLimiter {

    private static final long CLEANUP_INTERVAL_NANOS = Duration.ofMinutes(1).toNanos();

    private final Map<String, Bucket> buckets = new ConcurrentHashMap<>();
    private final AtomicLong lastCleanup;
    private final LongSupplier nanoClock;

    public InMemoryRateLimiter(LongSupplier nanoClock) {
        this.nanoClock = nanoClock;
        this.lastCleanup = new AtomicLong(nanoClock.getAsLong());
    }

    @Override
    public Duration tryAcquire(String key, RateLimitPolicy policy) {
        long now = nanoClock.getAsLong();
        removeFullBuckets(now);

        Duration[] wait = new Duration[1];
        buckets.compute(key, (ignored, bucket) -> {
            Bucket refilled = bucket == null ? new Bucket(policy, policy.capacity(), now) : bucket.refill(now);
            boolean accepted = refilled.tokens() >= 1;
            wait[0] = accepted ? Duration.ZERO : refilled.timeToNextToken();
            return accepted ? refilled.withoutOneToken() : refilled;
        });
        return wait[0];
    }

    int size() {
        return buckets.size();
    }

    /** A full bucket is the same as no bucket, so removing it keeps the memory bounded by the recent traffic. */
    private void removeFullBuckets(long now) {
        long last = lastCleanup.get();
        if (now - last >= CLEANUP_INTERVAL_NANOS && lastCleanup.compareAndSet(last, now)) {
            buckets.values().removeIf(bucket -> bucket.refill(now).tokens() >= bucket.policy().capacity());
        }
    }

    private record Bucket(RateLimitPolicy policy, double tokens, long updatedAt) {

        Bucket refill(long now) {
            double recovered = (now - updatedAt) / nanosPerToken();
            return new Bucket(policy, Math.min(policy.capacity(), tokens + recovered), now);
        }

        Bucket withoutOneToken() {
            return new Bucket(policy, tokens - 1, updatedAt);
        }

        Duration timeToNextToken() {
            return Duration.ofNanos((long) Math.ceil((1 - tokens) * nanosPerToken()));
        }

        private double nanosPerToken() {
            return (double) policy.period().toNanos() / policy.capacity();
        }
    }
}
