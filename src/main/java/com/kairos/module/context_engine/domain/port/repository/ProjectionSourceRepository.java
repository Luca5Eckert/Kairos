package com.kairos.module.context_engine.domain.port.repository;

import com.kairos.module.context_engine.domain.model.projection.ChunkProjection;
import com.kairos.module.context_engine.domain.model.projection.RebuildScope;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Reads the data that the graph is derived from. Never changes it.
 */
public interface ProjectionSourceRepository {

    /** @param after only sources after this id, or null for all */
    long countSources(RebuildScope scope, UUID after);

    /** Lists the sources of the scope, ordered by id. */
    List<UUID> findSourceIds(RebuildScope scope, UUID after, int limit);

    /**
     * Locks the source until the current transaction ends, with the same lock that claims chunks for processing.
     *
     * @return the author, or empty if the source no longer exists
     */
    Optional<UUID> lockSource(UUID sourceId);

    boolean hasUnfinishedChunks(UUID sourceId);

    /** Lists the chunks of a source after the given index, ordered by index. */
    List<ChunkProjection> findChunks(UUID sourceId, UUID authorId, int afterIndex, int limit);

    Set<UUID> findExistingChunkIds(Collection<UUID> chunkIds);
}
