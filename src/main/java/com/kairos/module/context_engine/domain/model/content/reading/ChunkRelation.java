package com.kairos.module.context_engine.domain.model.content.reading;

import java.util.UUID;

/** Relation extracted from a chunk. */
public record ChunkRelation(UUID chunkId, String subject, String predicate, String object) {
}
