package com.kairos.module.context_engine.infrastructure.telemetry;

import com.kairos.module.context_engine.domain.model.content.retry.ChunkFailureCode;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class MicrometerChunkRetryMetricsTest {

    @Test
    void recordsRetriesAndTheDueBacklog() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        MicrometerChunkRetryMetrics metrics = new MicrometerChunkRetryMetrics(registry);

        metrics.retryScheduled(ChunkFailureCode.LLM_UNAVAILABLE);
        metrics.retrySucceeded();
        metrics.failedForGood(ChunkFailureCode.LLM_REQUEST_REJECTED);
        metrics.dueChunks(7);

        assertThat(registry.get("kairos.ingestion.retry.scheduled").tag("code", "LLM_UNAVAILABLE").counter().count())
                .isEqualTo(1);
        assertThat(registry.get("kairos.ingestion.retry.succeeded").counter().count()).isEqualTo(1);
        assertThat(registry.get("kairos.ingestion.retry.final.failures").tag("code", "LLM_REQUEST_REJECTED")
                .counter().count()).isEqualTo(1);
        assertThat(registry.get("kairos.ingestion.retry.due").gauge().value()).isEqualTo(7);
    }
}
