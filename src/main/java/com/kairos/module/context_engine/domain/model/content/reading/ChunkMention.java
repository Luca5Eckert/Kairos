package com.kairos.module.context_engine.domain.model.content.reading;

import java.util.UUID;

/** Place where a concept appears in a chunk. The offsets are relative to the chunk content. */
public record ChunkMention(UUID chunkId, String concept, int startOffset, int endOffset) {
}
