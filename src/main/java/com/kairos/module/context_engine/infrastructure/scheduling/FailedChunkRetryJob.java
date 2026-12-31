package com.kairos.module.context_engine.infrastructure.scheduling;

import com.kairos.module.context_engine.application.use_case.RetryFailedChunksUseCase;
import com.kairos.module.context_engine.domain.model.content.retry.DueChunk;
import com.kairos.module.context_engine.domain.port.telemetry.ChunkRetryMetrics;
import com.kairos.module.context_engine.infrastructure.config.ChunkRetryProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Component
@ConditionalOnProperty(name = "kairos.ingestion.retry.enabled", havingValue = "true", matchIfMissing = true)
@Slf4j
public class FailedChunkRetryJob {

    private final RetryFailedChunksUseCase retryFailedChunksUseCase;
    private final ChunkRetryMetrics metrics;
    private final Clock clock;
    private final int maxInProgress;

    public FailedChunkRetryJob(RetryFailedChunksUseCase retryFailedChunksUseCase, ChunkRetryMetrics metrics,
                               Clock clock, ChunkRetryProperties properties) {
        this.retryFailedChunksUseCase = retryFailedChunksUseCase;
        this.metrics = metrics;
        this.clock = clock;
        this.maxInProgress = properties.maxInProgress();
    }

    @Scheduled(fixedDelayString = "${kairos.ingestion.retry.interval:1m}")
    public void retryFailedChunks() {
        Instant now = clock.instant();
        try {
            metrics.dueChunks(retryFailedChunksUseCase.countDue(now));
            Map<UUID, List<UUID>> chunksBySource = retryFailedChunksUseCase.findDue(now, maxInProgress).stream()
                    .collect(Collectors.groupingBy(DueChunk::sourceId, LinkedHashMap::new,
                            Collectors.mapping(DueChunk::chunkId, Collectors.toList())));
            chunksBySource.forEach((sourceId, chunkIds) -> retry(sourceId, chunkIds, now));
        } catch (RuntimeException exception) {
            log.error("Failed to look for chunks to retry", exception);
        }
    }

    private void retry(UUID sourceId, List<UUID> chunkIds, Instant now) {
        try {
            List<UUID> claimed = retryFailedChunksUseCase.retry(sourceId, chunkIds, now);
            if (!claimed.isEmpty()) {
                log.info("Retrying failed chunks automatically sourceId={} chunkIds={}", sourceId, claimed);
            }
        } catch (RuntimeException exception) {
            log.error("Failed to retry chunks of sourceId={}", sourceId, exception);
        }
    }
}
