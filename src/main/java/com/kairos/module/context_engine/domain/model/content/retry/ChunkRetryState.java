package com.kairos.module.context_engine.domain.model.content.retry;

import java.time.Instant;

/**
 * @param failedAttempts failures since the upload or the last manual retry
 * @param lastFailedAt   last failure, or null if there was none
 * @param nextRetryAt    when a failed chunk can be retried automatically, or null if it will not be
 * @param failureCode    reason of the last failure, or null if there was none or the chunk completed
 */
public record ChunkRetryState(
        int failedAttempts,
        Instant lastFailedAt,
        Instant nextRetryAt,
        ChunkFailureCode failureCode
) {
    public static final ChunkRetryState NONE = new ChunkRetryState(0, null, null, null);

    public ChunkRetryState failed(ChunkFailureCode code, Instant failedAt, Instant retryAt) {
        return new ChunkRetryState(failedAttempts + 1, failedAt, retryAt, code);
    }

    /** Keeps the count, so a failure to store the result still counts as one more attempt. */
    public ChunkRetryState completed() {
        return new ChunkRetryState(failedAttempts, lastFailedAt, null, null);
    }

    public boolean hasFailedBefore() {
        return failedAttempts > 0;
    }
}
