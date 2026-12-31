package com.kairos.module.context_engine.infrastructure.relational.repository.chunk;

import com.kairos.module.context_engine.domain.model.content.Chunk;
import com.kairos.module.context_engine.domain.model.content.ChunkProcessingStatus;
import com.kairos.module.context_engine.domain.model.content.retry.DueChunk;
import com.kairos.module.context_engine.domain.port.repository.ChunkRepository;
import com.kairos.module.context_engine.infrastructure.relational.entity.ChunkEntity;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Repository
@Transactional
public class SpringChunkRepositoryAdapter implements ChunkRepository {

    private static final Set<ChunkProcessingStatus> UNFINISHED =
            Set.of(ChunkProcessingStatus.PENDING, ChunkProcessingStatus.PROCESSING);

    private final JpaChunkRepository chunkRepository;

    public SpringChunkRepositoryAdapter(JpaChunkRepository chunkRepository) {
        this.chunkRepository = chunkRepository;
    }

    @Override
    public Chunk save(Chunk chunk) {
        var entity = ChunkEntity.create(chunk);

        var savedEntity = chunkRepository.save(entity);

        return savedEntity.toDomain();
    }

    @Override
    public List<Chunk> findAllBySourceId(UUID id) {
        return chunkRepository.findAllBySource_Id(id).stream()
                .map(ChunkEntity::toDomain)
                .toList();
    }

    @Override
    public List<Chunk> findAllNotProcessedBySourceId(UUID sourceId) {
        return findAllBySourceIdAndStatus(sourceId, ChunkProcessingStatus.PENDING);
    }

    @Override
    public List<Chunk> findAllBySourceIdAndStatus(UUID sourceId, ChunkProcessingStatus status) {
        return chunkRepository.findAllBySource_IdAndProcessingStatus(sourceId, status).stream()
                .map(ChunkEntity::toDomain)
                .toList();
    }

    @Override
    public List<Chunk> findAllByIds(List<UUID> ids) {
        return chunkRepository.findAllById(ids).stream()
                .map(ChunkEntity::toDomain)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<UUID> findStalledSourceIds(Instant cutoff) {
        return chunkRepository.findStalledSourceIds(UNFINISHED, cutoff);
    }

    @Override
    @Transactional(readOnly = true)
    public List<UUID> findStalledChunkIds(UUID sourceId, Instant cutoff) {
        return chunkRepository.findStalledChunkIds(sourceId, UNFINISHED, cutoff);
    }

    @Override
    public void claimUnfinished(List<UUID> chunkIds) {
        chunkRepository.updateStatus(chunkIds, UNFINISHED, ChunkProcessingStatus.PROCESSING, Instant.now());
    }

    @Override
    @Transactional(readOnly = true)
    public List<DueChunk> findDueForRetry(Instant now, int limit) {
        return chunkRepository.findDueForRetry(now, Limit.of(limit));
    }

    @Override
    @Transactional(readOnly = true)
    public long countDueForRetry(Instant now) {
        return chunkRepository.countByProcessingStatusAndNextRetryAtLessThanEqual(ChunkProcessingStatus.FAILED, now);
    }

    @Override
    @Transactional(readOnly = true)
    public long countRetriesInProgress() {
        return chunkRepository.countByProcessingStatusAndFailedAttemptsGreaterThan(ChunkProcessingStatus.PROCESSING, 0);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public List<UUID> claimDueForRetry(List<UUID> chunkIds, Instant now) {
        List<UUID> claimed = chunkRepository.lockDueForRetry(chunkIds, now);
        if (!claimed.isEmpty()) {
            chunkRepository.updateStatus(claimed, Set.of(ChunkProcessingStatus.FAILED),
                    ChunkProcessingStatus.PROCESSING, Instant.now());
        }
        return claimed;
    }

}
