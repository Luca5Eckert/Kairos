package com.kairos.module.context_engine.infrastructure.relational.projection;

import java.util.UUID;

public interface ConceptLinkProjection {
    String getSubject();

    String getPredicate();

    String getObject();

    UUID getChunkId();

    String getContent();

    UUID getSourceId();

    String getSourceTitle();
}
