package com.kairos.module.context_engine.domain.port.telemetry;

import com.kairos.module.context_engine.domain.model.content.retry.ChunkFailureCode;

public interface ChunkRetryMetrics {

    /** A failure got a date for its automatic retry. */
    void retryScheduled(ChunkFailureCode code);

    /** A chunk that had failed before was completed. */
    void retrySucceeded();

    /** A failure will not be retried automatically. */
    void failedForGood(ChunkFailureCode code);

    /** Number of failed chunks whose retry is due now. */
    void dueChunks(long count);
}
