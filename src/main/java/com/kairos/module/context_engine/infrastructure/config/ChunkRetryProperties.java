package com.kairos.module.context_engine.infrastructure.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/**
 * @param enabled        whether the job runs
 * @param interval       time between the end of a run and the next one
 * @param maxInProgress  largest number of chunks being retried at once, in all instances
 * @param maxAttempts    total attempts of a chunk, including the first one
 * @param initialBackoff delay after the first failure
 * @param multiplier     growth of the delay after each failure
 * @param maxBackoff     longest delay
 * @param jitter         largest fraction of the delay that is randomly removed, from 0 to 1
 */
@ConfigurationProperties(prefix = "kairos.ingestion.retry")
public record ChunkRetryProperties(
        @DefaultValue("true") boolean enabled,
        @DefaultValue("1m") Duration interval,
        @DefaultValue("20") int maxInProgress,
        @DefaultValue("5") int maxAttempts,
        @DefaultValue("1m") Duration initialBackoff,
        @DefaultValue("4") double multiplier,
        @DefaultValue("1h") Duration maxBackoff,
        @DefaultValue("0.2") double jitter
) {
    public ChunkRetryProperties {
        if (!interval.isPositive()) {
            throw new IllegalArgumentException("kairos.ingestion.retry.interval must be positive");
        }
        if (maxInProgress < 1) {
            throw new IllegalArgumentException("kairos.ingestion.retry.max-in-progress must be at least 1");
        }
    }
}
