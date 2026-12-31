package com.kairos.module.context_engine.infrastructure.config;

import com.kairos.module.context_engine.domain.policy.ChunkRetryPolicy;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.ThreadLocalRandom;

@Configuration
@EnableConfigurationProperties(ChunkRetryProperties.class)
public class ChunkRetryConfiguration {

    @Bean
    ChunkRetryPolicy chunkRetryPolicy(ChunkRetryProperties properties) {
        return new ChunkRetryPolicy(
                properties.maxAttempts(),
                properties.initialBackoff(),
                properties.multiplier(),
                properties.maxBackoff(),
                properties.jitter(),
                () -> ThreadLocalRandom.current().nextDouble()
        );
    }
}
