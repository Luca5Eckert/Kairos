package com.kairos.module.context_engine.application.use_case;

import com.kairos.module.context_engine.domain.event.RetrySourceContextEvent;
import com.kairos.module.context_engine.domain.model.content.retry.DueChunk;
import com.kairos.module.context_engine.domain.port.event.SourceEventPublisher;
import com.kairos.module.context_engine.domain.port.repository.ChunkRepository;
import com.kairos.module.context_engine.domain.port.repository.SourceRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Retries failed chunks whose date for the next attempt has come.
 */
@Component
@RequiredArgsConstructor
public class RetryFailedChunksUseCase {

    private final SourceRepository sourceRepository;
    private final ChunkRepository chunkRepository;
    private final SourceEventPublisher eventPublisher;

    public long countDue(Instant now) {
        return chunkRepository.countDueForRetry(now);
    }

    /**
     * Finds due chunks, leaving out as many as the retries still in progress. Without this, claimed chunks
     * could wait in memory long enough to be taken for abandoned and processed twice.
     */
    public List<DueChunk> findDue(Instant now, int maxInProgress) {
        long free = maxInProgress - chunkRepository.countRetriesInProgress();
        return free > 0 ? chunkRepository.findDueForRetry(now, (int) free) : List.of();
    }

    /**
     * Claims the chunks of one source that are still due and publishes them for processing.
     * The source is locked because the manual retry uses the same lock.
     *
     * @return the chunks that were claimed
     */
    @Transactional
    public List<UUID> retry(UUID sourceId, List<UUID> chunkIds, Instant now) {
        if (sourceRepository.findByIdForUpdate(sourceId).isEmpty()) {
            return List.of();
        }
        List<UUID> claimed = chunkRepository.claimDueForRetry(chunkIds, now);
        if (!claimed.isEmpty()) {
            eventPublisher.send(new RetrySourceContextEvent(sourceId, claimed));
        }
        return claimed;
    }
}
