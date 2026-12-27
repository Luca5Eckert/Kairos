package com.kairos.module.context_engine.infrastructure.relational.projection;

import java.util.UUID;

public interface RelatedSourceProjection {
    UUID getSourceId();

    String getSourceTitle();

    String getConcept();
}
