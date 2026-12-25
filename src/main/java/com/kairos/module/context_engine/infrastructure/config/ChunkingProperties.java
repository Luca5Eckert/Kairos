package com.kairos.module.context_engine.infrastructure.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param maxTokens largest chunk, in tokens
 * @param minTokens paragraphs smaller than this are joined to a neighbor when both fit
 */
@ConfigurationProperties(prefix = "kairos.ingestion.chunking")
public record ChunkingProperties(int maxTokens, int minTokens) {

    public ChunkingProperties {
        maxTokens = maxTokens > 0 ? maxTokens : 200;
        minTokens = minTokens > 0 ? minTokens : 20;
        if (minTokens > maxTokens) {
            throw new IllegalArgumentException("minTokens must not be greater than maxTokens");
        }
    }
}
