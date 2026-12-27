package com.kairos.module.context_engine.domain.model.knowledge.graph;

import java.util.UUID;

/** Relation between two concepts with the chunk that supports it. */
public record ConceptCitation(
        String subject,
        String predicate,
        String object,
        UUID chunkId,
        String content,
        UUID sourceId,
        String sourceTitle
) {
}
