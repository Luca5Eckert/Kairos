package com.kairos.module.context_engine.infrastructure.relational.repository.chunk;

import com.kairos.module.context_engine.domain.model.content.ChunkProcessingStatus;
import com.kairos.module.context_engine.domain.model.content.retry.DueChunk;
import com.kairos.module.context_engine.infrastructure.relational.entity.ChunkEntity;
import com.kairos.module.context_engine.infrastructure.relational.projection.PassageCandidateProjection;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * Repository interface for managing {@link ChunkEntity} persistence and pgvector operations.
 */
@Repository
public interface JpaChunkRepository extends JpaRepository<ChunkEntity, UUID> {

    List<ChunkEntity> findAllBySource_Id(UUID sourceId);

    /**
     * Executes a native pgvector cosine distance search and returns a projection with the chunk ID and dense score.
     * @param queryVector The dense embedding representation of the query.
     * @param limit The top-k threshold.
     * @return A list of passage candidates with their chunk ID and dense score, ordered by the shortest cosine distance.
     */
    @Query(value = """
        SELECT
            c.id AS chunkId,
            1 - (c.embedding <=> cast(:queryVector AS vector)) AS denseScore
        FROM chunks c
        JOIN sources s ON s.id = c.source_id
        WHERE c.embedding IS NOT NULL
          AND s.author_id = :userId
        ORDER BY c.embedding <=> cast(:queryVector AS vector)
        LIMIT :limit
        """, nativeQuery = true)
    List<PassageCandidateProjection> findCandidates(
            @Param("queryVector") float[] queryVector,
            @Param("userId") UUID userId,
            @Param("limit") int limit
    );

    List<ChunkEntity> findAllBySource_IdAndProcessingStatus(UUID sourceId,
                                                            com.kairos.module.context_engine.domain.model.content.ChunkProcessingStatus status);

    List<ChunkEntity> findAllByIdInAndSource_AuthorId(List<UUID> ids, UUID authorId);

    @Query("""
            select distinct c.source.id from ChunkEntity c
            where c.processingStatus in :unfinished
              and not exists (
                  select recent.id from ChunkEntity recent
                  where recent.source.id = c.source.id and recent.updatedAt >= :cutoff
              )
            """)
    List<UUID> findStalledSourceIds(@Param("unfinished") Collection<ChunkProcessingStatus> unfinished,
                                    @Param("cutoff") Instant cutoff);

    @Query("""
            select c.id from ChunkEntity c
            where c.source.id = :sourceId
              and c.processingStatus in :unfinished
              and not exists (
                  select recent.id from ChunkEntity recent
                  where recent.source.id = :sourceId and recent.updatedAt >= :cutoff
              )
            order by c.index
            """)
    List<UUID> findStalledChunkIds(@Param("sourceId") UUID sourceId,
                                   @Param("unfinished") Collection<ChunkProcessingStatus> unfinished,
                                   @Param("cutoff") Instant cutoff);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update ChunkEntity c
            set c.processingStatus = :status, c.updatedAt = :updatedAt
            where c.id in :ids and c.processingStatus in :unfinished
            """)
    int updateStatus(@Param("ids") Collection<UUID> ids,
                     @Param("unfinished") Collection<ChunkProcessingStatus> unfinished,
                     @Param("status") ChunkProcessingStatus status,
                     @Param("updatedAt") Instant updatedAt);

    @Query("""
            select new com.kairos.module.context_engine.domain.model.content.retry.DueChunk(c.id, c.source.id)
            from ChunkEntity c
            where c.processingStatus = com.kairos.module.context_engine.domain.model.content.ChunkProcessingStatus.FAILED
              and c.nextRetryAt <= :now
            order by c.nextRetryAt, c.id
            """)
    List<DueChunk> findDueForRetry(@Param("now") Instant now, Limit limit);

    long countByProcessingStatusAndNextRetryAtLessThanEqual(ChunkProcessingStatus status, Instant now);

    long countByProcessingStatusAndFailedAttemptsGreaterThan(ChunkProcessingStatus status, int failedAttempts);

    /** Locks the chunks that can be claimed, skipping those another transaction is claiming. */
    @Query(value = """
            SELECT id FROM chunks
            WHERE id IN (:ids)
              AND processing_status = 'FAILED'
              AND next_retry_at <= :now
            ORDER BY chunk_index
            FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    List<UUID> lockDueForRetry(@Param("ids") Collection<UUID> ids, @Param("now") Instant now);
}
