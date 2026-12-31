package com.kairos.module.context_engine.infrastructure.telemetry;

import com.kairos.module.context_engine.domain.model.content.retry.ChunkFailureCode;
import com.kairos.module.context_engine.domain.port.telemetry.ChunkRetryMetrics;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

import java.util.concurrent.atomic.AtomicLong;

@Component
public class MicrometerChunkRetryMetrics implements ChunkRetryMetrics {

    private static final String CODE = "code";

    private final MeterRegistry meterRegistry;
    private final AtomicLong due = new AtomicLong();

    public MicrometerChunkRetryMetrics(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
        Gauge.builder("kairos.ingestion.retry.due", due, AtomicLong::get)
                .description("Failed chunks whose automatic retry is due, at the last run of the job")
                .register(meterRegistry);
    }

    @Override
    public void retryScheduled(ChunkFailureCode code) {
        meterRegistry.counter("kairos.ingestion.retry.scheduled", CODE, code.name()).increment();
    }

    @Override
    public void retrySucceeded() {
        meterRegistry.counter("kairos.ingestion.retry.succeeded").increment();
    }

    @Override
    public void failedForGood(ChunkFailureCode code) {
        meterRegistry.counter("kairos.ingestion.retry.final.failures", CODE, code.name()).increment();
    }

    @Override
    public void dueChunks(long count) {
        due.set(count);
    }
}
