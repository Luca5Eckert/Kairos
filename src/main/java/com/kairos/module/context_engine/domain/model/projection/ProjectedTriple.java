package com.kairos.module.context_engine.domain.model.projection;

import com.kairos.module.context_engine.domain.model.knowledge.Concept;

/**
 * A triple as PostgreSQL stores it.
 *
 * @param weight null when PostgreSQL does not know it
 */
public record ProjectedTriple(Concept subject, String predicate, Concept object, Double weight) {
}
