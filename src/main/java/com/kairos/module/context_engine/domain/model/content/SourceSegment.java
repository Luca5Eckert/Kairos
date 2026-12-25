package com.kairos.module.context_engine.domain.model.content;

/**
 * A verbatim piece of a source. {@code start} (inclusive) and {@code end} (exclusive) are Java string
 * indexes, so {@code content.substring(start, end)} equals {@code text}.
 */
public record SourceSegment(String text, int start, int end) {

    public SourceSegment {
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("Segment text cannot be null or blank");
        }
        if (start < 0 || end - start != text.length()) {
            throw new IllegalArgumentException("Segment range must match its text");
        }
    }
}
