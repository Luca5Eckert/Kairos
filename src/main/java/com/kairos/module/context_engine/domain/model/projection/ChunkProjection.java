package com.kairos.module.context_engine.domain.model.projection;

import java.util.List;
import java.util.UUID;

/**
 * What the graph must hold for one chunk.
 *
 * @param invalidTriples triples left out because the subject, the predicate, or the object is missing
 */
public record ChunkProjection(
        UUID chunkId,
        int index,
        UUID userId,
        List<ProjectedTriple> triples,
        int invalidTriples
) {
}
