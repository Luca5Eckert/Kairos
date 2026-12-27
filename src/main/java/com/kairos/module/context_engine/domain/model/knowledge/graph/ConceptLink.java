package com.kairos.module.context_engine.domain.model.knowledge.graph;

import java.util.UUID;

/** Relation between two concepts, found in one source. */
public record ConceptLink(String subject, String predicate, String object, UUID sourceId) {
}
