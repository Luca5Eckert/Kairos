package com.kairos.module.context_engine.infrastructure.config;

import com.kairos.module.context_engine.domain.policy.ChunkRetryPolicy;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class ChunkRetryPropertiesTest {

    private final ApplicationContextRunner context = new ApplicationContextRunner()
            .withUserConfiguration(ChunkRetryConfiguration.class);

    @Test
    void hasDefaultsAndCreatesThePolicy() {
        context.run(started -> {
            assertThat(started).hasSingleBean(ChunkRetryPolicy.class);
            assertThat(started.getBean(ChunkRetryProperties.class)).isEqualTo(new ChunkRetryProperties(
                    true, Duration.ofMinutes(1), 20, 5, Duration.ofMinutes(1), 4, Duration.ofHours(1), 0.2));
        });
    }

    @Test
    void refusesToStartWithInvalidSettings() {
        context.withPropertyValues("kairos.ingestion.retry.max-in-progress=0").run(failed -> assertThat(failed).hasFailed());
        context.withPropertyValues("kairos.ingestion.retry.interval=0s").run(failed -> assertThat(failed).hasFailed());
        context.withPropertyValues("kairos.ingestion.retry.jitter=2").run(failed -> assertThat(failed).hasFailed());
    }
}
