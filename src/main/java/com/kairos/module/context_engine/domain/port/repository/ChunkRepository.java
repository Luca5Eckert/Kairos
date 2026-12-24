package com.kairos.module.context_engine.domain.port.repository;

import com.kairos.module.context_engine.domain.model.content.Chunk;
import com.kairos.module.context_engine.domain.model.content.ChunkProcessingStatus;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface ChunkRepository {
    Chunk save(Chunk chunk);

    List<Chunk> findAllBySourceId(UUID id);

    List<Chunk> findAllNotProcessedBySourceId(UUID sourceId);

    List<Chunk> findAllBySourceIdAndStatus(UUID sourceId, ChunkProcessingStatus status);

    List<Chunk> findAllByIds(List<UUID> ids);

    /**
     * Finds sources with unfinished chunks in which no chunk changed since {@code cutoff}.
     * Chunks are claimed together and processed one by one, so activity is measured per source.
     */
    List<UUID> findStalledSourceIds(Instant cutoff);

    /** Finds the unfinished chunks of a source, or none if any of its chunks changed since {@code cutoff}. */
    List<UUID> findStalledChunkIds(UUID sourceId, Instant cutoff);

    /** Marks the given chunks as processing, ignoring the ones that already finished. */
    void claimUnfinished(List<UUID> chunkIds);
}
