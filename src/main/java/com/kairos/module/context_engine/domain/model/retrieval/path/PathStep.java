package com.kairos.module.context_engine.domain.model.retrieval.path;

import java.util.UUID;

/**
 * One step of a path between two concepts, in reading order.
 *
 * @param reversed true when the relation in the source goes from {@code to} to {@code from}
 * @param chunkId  chunk that supports the relation
 */
public record PathStep(String from, String predicate, String to, boolean reversed, UUID chunkId) {
}
