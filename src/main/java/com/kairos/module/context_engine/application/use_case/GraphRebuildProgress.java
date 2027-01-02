package com.kairos.module.context_engine.application.use_case;

import com.kairos.module.context_engine.application.command.RebuildGraphProjectionCommand;
import com.kairos.module.context_engine.domain.model.projection.ChunkProjection;
import com.kairos.module.context_engine.domain.model.projection.ProjectionChanges;
import com.kairos.module.context_engine.domain.model.projection.RebuildReport;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

/** Counts of a graph rebuild while it runs, and the decision to stop it. */
final class GraphRebuildProgress {

    /** Failures in a row that show that a database is down, and not that a source is broken. */
    private static final int MAX_CONSECUTIVE_FAILURES = 3;

    private final RebuildGraphProjectionCommand command;
    private final long total;
    private final long startedAt = System.nanoTime();

    private long visited;
    private long reconciled;
    private long busy;
    private long failed;
    private long chunks;
    private long invalidTriples;
    private ProjectionChanges changes = ProjectionChanges.NONE;

    private int consecutiveFailures;
    private boolean aborted;
    /** The last source before the current sequence of failures. */
    private UUID resumeAfter;

    GraphRebuildProgress(RebuildGraphProjectionCommand command, long total) {
        this.command = command;
        this.total = total;
        this.resumeAfter = command.resumeAfter();
    }

    RebuildGraphProjectionCommand command() {
        return command;
    }

    long total() {
        return total;
    }

    long visited() {
        return visited;
    }

    boolean aborted() {
        return aborted;
    }

    void visit() {
        visited++;
    }

    void add(UUID sourceId, SourceResult result) {
        consecutiveFailures = 0;
        resumeAfter = sourceId;
        if (result.busy()) {
            busy++;
            return;
        }
        reconciled++;
        chunks += result.chunks();
        invalidTriples += result.invalidTriples();
        add(result.changes());
    }

    void add(ProjectionChanges found) {
        changes = changes.plus(found);
    }

    void fail() {
        failed++;
        consecutiveFailures++;
        if (consecutiveFailures >= MAX_CONSECUTIVE_FAILURES) {
            abort();
        }
    }

    void abort() {
        aborted = true;
    }

    RebuildReport report() {
        return new RebuildReport(reconciled, busy, failed, chunks, invalidTriples, changes, aborted,
                aborted ? resumeAfter : null, Duration.ofNanos(System.nanoTime() - startedAt));
    }

    record SourceResult(boolean busy, long chunks, long invalidTriples, ProjectionChanges changes) {

        static final SourceResult EMPTY = new SourceResult(false, 0, 0, ProjectionChanges.NONE);
        static final SourceResult BUSY = new SourceResult(true, 0, 0, ProjectionChanges.NONE);

        SourceResult plus(List<ChunkProjection> batch, ProjectionChanges batchChanges) {
            return new SourceResult(
                    busy,
                    chunks + batch.size(),
                    invalidTriples + batch.stream().mapToInt(ChunkProjection::invalidTriples).sum(),
                    changes.plus(batchChanges)
            );
        }
    }
}
