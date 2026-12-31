package com.kairos.module.context_engine.domain.policy;

import com.kairos.module.context_engine.domain.model.content.retry.ChunkFailureCode;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.function.DoubleSupplier;

/**
 * Decides if and when a failed chunk is retried automatically, with exponential backoff.
 * The jitter only shortens the delay, so {@code maxBackoff} is never exceeded.
 */
public class ChunkRetryPolicy {

    private final int maxAttempts;
    private final Duration initialBackoff;
    private final double multiplier;
    private final Duration maxBackoff;
    private final double jitter;
    private final DoubleSupplier random;

    /**
     * @param maxAttempts total attempts of a chunk, including the first one
     * @param jitter      largest fraction of the delay that can be removed, from 0 to 1
     * @param random      numbers from 0 to 1
     */
    public ChunkRetryPolicy(int maxAttempts, Duration initialBackoff, double multiplier, Duration maxBackoff,
                            double jitter, DoubleSupplier random) {
        if (maxAttempts < 1) {
            throw new IllegalArgumentException("maxAttempts must be at least 1");
        }
        if (!initialBackoff.isPositive()) {
            throw new IllegalArgumentException("initialBackoff must be positive");
        }
        if (maxBackoff.compareTo(initialBackoff) < 0) {
            throw new IllegalArgumentException("maxBackoff must not be less than initialBackoff");
        }
        if (!(multiplier >= 1) || Double.isInfinite(multiplier)) {
            throw new IllegalArgumentException("multiplier must be at least 1");
        }
        if (!(jitter >= 0 && jitter <= 1)) {
            throw new IllegalArgumentException("jitter must be between 0 and 1");
        }
        this.maxAttempts = maxAttempts;
        this.initialBackoff = initialBackoff;
        this.multiplier = multiplier;
        this.maxBackoff = maxBackoff;
        this.jitter = jitter;
        this.random = random;
    }

    /**
     * @param failedAttempts failures so far, including the one at {@code failedAt}
     * @return when to retry, or empty if the failure is final
     */
    public Optional<Instant> nextRetryAt(int failedAttempts, ChunkFailureCode code, Instant failedAt) {
        if (code.isPermanent() || failedAttempts >= maxAttempts) {
            return Optional.empty();
        }
        double exponential = initialBackoff.toMillis() * Math.pow(multiplier, failedAttempts - 1.0);
        double delay = Math.min(exponential, maxBackoff.toMillis());
        return Optional.of(failedAt.plusMillis(Math.round(delay * (1 - jitter * random.getAsDouble()))));
    }
}
