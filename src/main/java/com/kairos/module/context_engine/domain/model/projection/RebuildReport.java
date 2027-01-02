package com.kairos.module.context_engine.domain.model.projection;

import java.time.Duration;
import java.util.UUID;

/**
 * @param busy        sources skipped because their chunks were waiting for processing or being processed
 * @param aborted     whether the run stopped before the end
 * @param resumeAfter where an aborted run can continue from, or null to start again
 */
public record RebuildReport(
        long reconciled,
        long busy,
        long failed,
        long chunks,
        long invalidTriples,
        ProjectionChanges changes,
        boolean aborted,
        UUID resumeAfter,
        Duration duration
) {
    /** Whether the whole scope was reconciled. */
    public boolean isComplete() {
        return !aborted && busy == 0 && failed == 0;
    }
}
