package com.kairos.module.context_engine.domain.model.content.retry;

import java.util.UUID;

/** A failed chunk whose next automatic retry is due. */
public record DueChunk(UUID chunkId, UUID sourceId) {
}
