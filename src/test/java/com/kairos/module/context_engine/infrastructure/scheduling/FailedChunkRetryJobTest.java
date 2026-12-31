package com.kairos.module.context_engine.infrastructure.scheduling;

import com.kairos.module.context_engine.application.use_case.RetryFailedChunksUseCase;
import com.kairos.module.context_engine.domain.model.content.retry.DueChunk;
import com.kairos.module.context_engine.domain.port.telemetry.ChunkRetryMetrics;
import com.kairos.module.context_engine.infrastructure.config.ChunkRetryConfiguration;
import com.kairos.module.context_engine.infrastructure.config.ChunkRetryProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FailedChunkRetryJobTest {

    private static final Instant NOW = Instant.parse("2026-12-30T12:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    @Mock RetryFailedChunksUseCase useCase;
    @Mock ChunkRetryMetrics metrics;

    private FailedChunkRetryJob job;

    @BeforeEach
    void setUp() {
        job = new FailedChunkRetryJob(useCase, metrics, CLOCK, new ChunkRetryProperties(
                true, Duration.ofMinutes(1), 20, 5, Duration.ofMinutes(1), 4, Duration.ofHours(1), 0.2));
    }

    @Test
    void retriesTheChunksOfEachSourceEvenWhenOneFails() {
        UUID failing = UUID.randomUUID();
        UUID healthy = UUID.randomUUID();
        DueChunk first = new DueChunk(UUID.randomUUID(), healthy);
        DueChunk other = new DueChunk(UUID.randomUUID(), failing);
        DueChunk second = new DueChunk(UUID.randomUUID(), healthy);
        when(useCase.countDue(NOW)).thenReturn(3L);
        when(useCase.findDue(NOW, 20)).thenReturn(List.of(other, first, second));
        when(useCase.retry(failing, List.of(other.chunkId()), NOW)).thenThrow(new IllegalStateException("database error"));
        when(useCase.retry(healthy, List.of(first.chunkId(), second.chunkId()), NOW)).thenReturn(List.of(first.chunkId()));

        assertThatCode(job::retryFailedChunks).doesNotThrowAnyException();

        verify(metrics).dueChunks(3);
        verify(useCase).retry(healthy, List.of(first.chunkId(), second.chunkId()), NOW);
    }

    @Test
    void doesNothingWithoutDueChunks() {
        when(useCase.findDue(NOW, 20)).thenReturn(List.of());

        job.retryFailedChunks();

        verify(metrics).dueChunks(0);
        verify(useCase, never()).retry(any(), any(), any());
    }

    @Test
    void survivesFailureWhileLookingForChunks() {
        when(useCase.countDue(NOW)).thenThrow(new IllegalStateException("database down"));

        assertThatCode(job::retryFailedChunks).doesNotThrowAnyException();
    }

    @Test
    void canBeDisabled() {
        ApplicationContextRunner context = new ApplicationContextRunner()
                .withUserConfiguration(ChunkRetryConfiguration.class, FailedChunkRetryJob.class)
                .withBean(RetryFailedChunksUseCase.class, () -> useCase)
                .withBean(ChunkRetryMetrics.class, () -> metrics)
                .withBean(Clock.class, () -> CLOCK);

        context.run(started -> assertThat(started).hasSingleBean(FailedChunkRetryJob.class));
        context.withPropertyValues("kairos.ingestion.retry.enabled=false")
                .run(started -> assertThat(started).doesNotHaveBean(FailedChunkRetryJob.class));
    }
}
