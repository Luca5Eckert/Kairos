package com.kairos.module.context_engine.domain.model.knowledge.graph;

import java.util.Locale;
import java.util.UUID;

/**
 * @param minDegree minimum number of different concepts connected to a concept
 * @param concept   center of the graph, or null for the whole graph
 * @param depth     distance from the center, used only with {@code concept}
 * @param sourceId  keeps only the relations of this source, or null for every source
 * @param limit     maximum number of concepts
 */
public record GraphFilter(int minDegree, String concept, int depth, UUID sourceId, int limit) {

    private static final int DEFAULT_DEPTH = 1;
    private static final int MAX_DEPTH = 3;
    private static final int DEFAULT_LIMIT = 200;
    private static final int MAX_LIMIT = 1000;

    public GraphFilter {
        if (minDegree < 0) {
            throw new IllegalArgumentException("Minimum degree cannot be negative");
        }
        if (depth < 1 || depth > MAX_DEPTH) {
            throw new IllegalArgumentException("Depth must be between 1 and " + MAX_DEPTH);
        }
        if (limit < 1 || limit > MAX_LIMIT) {
            throw new IllegalArgumentException("Limit must be between 1 and " + MAX_LIMIT);
        }
        concept = concept == null || concept.isBlank() ? null : concept.strip().toLowerCase(Locale.ROOT);
    }

    /** Applies the default to every value that was not informed. */
    public static GraphFilter of(Integer minDegree, String concept, Integer depth, UUID sourceId, Integer limit) {
        return new GraphFilter(
                minDegree == null ? 0 : minDegree,
                concept,
                depth == null ? DEFAULT_DEPTH : depth,
                sourceId,
                limit == null ? DEFAULT_LIMIT : limit
        );
    }
}
