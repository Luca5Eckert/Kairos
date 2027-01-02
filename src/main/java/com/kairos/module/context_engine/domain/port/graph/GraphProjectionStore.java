package com.kairos.module.context_engine.domain.port.graph;

import com.kairos.module.context_engine.domain.model.projection.ChunkProjection;
import com.kairos.module.context_engine.domain.model.projection.ProjectionChanges;

import java.util.List;
import java.util.UUID;

/**
 * Compares the graph with the content of PostgreSQL and fixes it. Every operation can be repeated.
 */
public interface GraphProjectionStore {

    /** Creates the indexes that the other operations need to be fast. */
    void prepare();

    /**
     * Makes the graph hold exactly the given projections for their chunks, all or nothing.
     *
     * @param dryRun only count the differences
     */
    ProjectionChanges reconcile(List<ChunkProjection> projections, boolean dryRun);

    /**
     * Lists chunks that the graph mentions, in order.
     *
     * @param userId only what belongs to this user, or null for every user
     * @param after  the last id already read, or an empty string
     */
    List<String> findChunkIds(UUID userId, String after, int limit);

    /** Removes everything the graph holds for the given chunks. Shared concepts stay. */
    ProjectionChanges removeChunks(List<String> chunkIds, boolean dryRun);
}
