package com.kairos.module.context_engine.infrastructure.scheduling;

import com.kairos.module.context_engine.application.use_case.RecoverStalledSourcesUseCase;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

@Component
@Slf4j
public class StalledSourceRecoveryJob {

    private final RecoverStalledSourcesUseCase recoverStalledSourcesUseCase;
    private final Clock clock;
    private final Duration stalledAfter;

    public StalledSourceRecoveryJob(
            RecoverStalledSourcesUseCase recoverStalledSourcesUseCase,
            Clock clock,
            @Value("${kairos.ingestion.stalled-after-ms:1800000}") long stalledAfterMs
    ) {
        this.recoverStalledSourcesUseCase = recoverStalledSourcesUseCase;
        this.clock = clock;
        this.stalledAfter = Duration.ofMillis(stalledAfterMs);
    }

    @Scheduled(fixedDelayString = "${kairos.ingestion.recovery-interval-ms:300000}")
    public void recoverStalledSources() {
        Instant cutoff = clock.instant().minus(stalledAfter);
        try {
            recoverStalledSourcesUseCase.findStalled(cutoff).forEach(sourceId -> recover(sourceId, cutoff));
        } catch (RuntimeException exception) {
            log.error("Failed to look for stalled sources", exception);
        }
    }

    private void recover(UUID sourceId, Instant cutoff) {
        try {
            int resumed = recoverStalledSourcesUseCase.recover(sourceId, cutoff);
            if (resumed > 0) {
                log.warn("Resumed {} stalled chunk(s) of sourceId={}", resumed, sourceId);
            }
        } catch (RuntimeException exception) {
            log.error("Failed to resume stalled sourceId={}", sourceId, exception);
        }
    }
}
