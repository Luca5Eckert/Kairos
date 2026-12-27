package com.kairos.module.context_engine.infrastructure.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;

@ConfigurationProperties(prefix = "kairos.retrieval")
public record RetrievalProperties(
        int semanticAnchorLimit,
        int graphPassageLimit,
        int tripleCandidateLimit,
        int recognitionSeedLimit,
        double seedMinScore,
        double seedRelativeThreshold,
        int maxQuestionLength
) {
    public RetrievalProperties(int semanticAnchorLimit, int graphPassageLimit, int tripleCandidateLimit,
                               int recognitionSeedLimit, double seedMinScore, double seedRelativeThreshold) {
        this(semanticAnchorLimit, graphPassageLimit, tripleCandidateLimit, recognitionSeedLimit,
                seedMinScore, seedRelativeThreshold, 0);
    }

    @ConstructorBinding
    public RetrievalProperties {
        semanticAnchorLimit = positiveOrDefault(semanticAnchorLimit, 10);
        graphPassageLimit = positiveOrDefault(graphPassageLimit, 20);
        tripleCandidateLimit = positiveOrDefault(tripleCandidateLimit, 30);
        recognitionSeedLimit = positiveOrDefault(recognitionSeedLimit, 10);
        seedMinScore = positiveOrDefault(seedMinScore, 0.45d);
        seedRelativeThreshold = positiveOrDefault(seedRelativeThreshold, 0.85d);
        maxQuestionLength = positiveOrDefault(maxQuestionLength, 1_000);
    }

    private static int positiveOrDefault(int value, int defaultValue) {
        return value > 0 ? value : defaultValue;
    }

    private static double positiveOrDefault(double value, double defaultValue) {
        return Double.isFinite(value) && value > 0 ? value : defaultValue;
    }
}
