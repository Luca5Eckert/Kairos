package com.kairos.module.context_engine.domain.model.content.mention;

/**
 * Place where a concept appears in a chunk. The offsets are relative to the chunk content.
 *
 * @param concept     key of the concept
 * @param startOffset position of the first character
 * @param endOffset   position after the last character
 */
public record ConceptMention(String concept, int startOffset, int endOffset) {
}
