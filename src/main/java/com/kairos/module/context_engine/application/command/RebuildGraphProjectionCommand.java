package com.kairos.module.context_engine.application.command;

import com.kairos.module.context_engine.domain.model.projection.RebuildScope;

import java.util.UUID;

/**
 * @param dryRun      only count the differences, without changing the graph
 * @param batchSize   largest number of chunks in memory and in each Neo4j transaction
 * @param resumeAfter last source already reconciled by a previous run, or null
 */
public record RebuildGraphProjectionCommand(
        RebuildScope scope,
        boolean dryRun,
        int batchSize,
        UUID resumeAfter
) {
    public RebuildGraphProjectionCommand {
        if (batchSize < 1) {
            throw new IllegalArgumentException("The batch size must be at least 1");
        }
    }
}
