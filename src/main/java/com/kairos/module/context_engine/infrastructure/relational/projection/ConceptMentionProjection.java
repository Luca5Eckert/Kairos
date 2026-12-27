package com.kairos.module.context_engine.infrastructure.relational.projection;

import java.util.UUID;

public interface ConceptMentionProjection {
    UUID getChunkId();

    String getConcept();

    Integer getStartOffset();

    Integer getEndOffset();
}
