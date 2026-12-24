package com.kairos.module.context_engine.application.use_case;

import com.kairos.module.context_engine.domain.event.RetrySourceContextEvent;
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
 * Resumes sources whose in-memory processing was lost, for example after a restart.
 */
@Component
@RequiredArgsConstructor
public class RecoverStalledSourcesUseCase {

    private final SourceRepository sourceRepository;
    private final ChunkRepository chunkRepository;
    private final SourceEventPublisher eventPublisher;

    public List<UUID> findStalled(Instant cutoff) {
        return chunkRepository.findStalledSourceIds(cutoff);
    }

    /**
     * Claims the unfinished chunks of one source and publishes them for processing.
     * The source is locked and checked again, so concurrent instances do not claim it twice.
     *
     * @return how many chunks were resumed
     */
    @Transactional
    public int recover(UUID sourceId, Instant cutoff) {
        if (sourceRepository.findByIdForUpdate(sourceId).isEmpty()) {
            return 0;
        }
        List<UUID> chunkIds = chunkRepository.findStalledChunkIds(sourceId, cutoff);
        if (chunkIds.isEmpty()) {
            return 0;
        }
        chunkRepository.claimUnfinished(chunkIds);
        eventPublisher.send(new RetrySourceContextEvent(sourceId, chunkIds));
        return chunkIds.size();
    }
}
