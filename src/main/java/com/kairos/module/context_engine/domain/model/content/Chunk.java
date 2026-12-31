package com.kairos.module.context_engine.domain.model.content;

import com.kairos.module.context_engine.domain.model.content.retry.ChunkFailureCode;
import com.kairos.module.context_engine.domain.model.content.retry.ChunkRetryState;

import java.time.Instant;
import java.util.UUID;

/**
 * Represents a chunk of text extracted from a source document.
 */
public class Chunk {

    private final UUID id;

    private final Source source;
    private final String content;

    /** Position in the source content, or null for chunks created before positions were stored. */
    private final Integer startOffset;
    private final Integer endOffset;

    private final int index;
    private ChunkProcessingStatus processingStatus;

    private float[] embedding;

    private ChunkRetryState retryState;

    public Chunk(UUID id, Source source, String content, int index, boolean processed, float[] embedding) {
        this(id, source, content, index,
                processed ? ChunkProcessingStatus.COMPLETED : ChunkProcessingStatus.PENDING,
                embedding);
    }

    public Chunk(UUID id, Source source, String content, int index, ChunkProcessingStatus processingStatus, float[] embedding) {
        this(id, source, content, index, processingStatus, embedding, null, null);
    }

    public Chunk(UUID id, Source source, String content, int index, ChunkProcessingStatus processingStatus,
                 float[] embedding, Integer startOffset, Integer endOffset) {
        this(id, source, content, index, processingStatus, embedding, startOffset, endOffset, ChunkRetryState.NONE);
    }

    public Chunk(UUID id, Source source, String content, int index, ChunkProcessingStatus processingStatus,
                 float[] embedding, Integer startOffset, Integer endOffset, ChunkRetryState retryState) {
        this.id = id;
        this.source = source;
        this.content = content;
        this.index = index;
        this.processingStatus = processingStatus;
        this.embedding = embedding;
        this.startOffset = startOffset;
        this.endOffset = endOffset;
        this.retryState = retryState;
    }

    public Chunk(UUID id, Source source, String content, int index, boolean processed) {
        this(id, source, content, index, processed, null);
    }



    public static Chunk create(Source source, String content, int index, float[] embedding) {
        return new Chunk(UUID.randomUUID(), source, content, index, false, embedding);
    }

    public static Chunk create(UUID id, Source source, String content, int index, boolean processed, float[] embedding) {
        return new Chunk(id, source, content, index, processed, embedding);
    }

    public static Chunk create(Source source, String content, int index) {
        return new Chunk(UUID.randomUUID(), source, content, index, false);
    }

    public static Chunk create(Source source, SourceSegment segment, int index) {
        return new Chunk(UUID.randomUUID(), source, segment.text(), index, ChunkProcessingStatus.PENDING, null,
                segment.start(), segment.end());
    }

    public void addEmbedding(float[] embedding) {
        if (embedding == null || embedding.length == 0) {
            throw new IllegalArgumentException("Embedding cannot be null or empty");
        }
        this.embedding = embedding;
    }

    public void markAsProcessed() {
        this.processingStatus = ChunkProcessingStatus.COMPLETED;
        this.retryState = retryState.completed();
    }

    public void markAsProcessing() {
        this.processingStatus = ChunkProcessingStatus.PROCESSING;
    }

    /** Starts a manual retry, which gives the chunk all its automatic attempts back. */
    public void restartProcessing() {
        this.processingStatus = ChunkProcessingStatus.PROCESSING;
        this.retryState = ChunkRetryState.NONE;
    }

    /** @param nextRetryAt when to retry automatically, or null if the failure is final */
    public void markAsFailed(ChunkFailureCode code, Instant failedAt, Instant nextRetryAt) {
        this.processingStatus = ChunkProcessingStatus.FAILED;
        this.retryState = retryState.failed(code, failedAt, nextRetryAt);
    }

    public ChunkRetryState getRetryState() {
        return retryState;
    }

    public UUID getId() {
        return id;
    }

    public Source getSource() {
        return source;
    }

    public String getContent() {
        return content;
    }

    public Integer getStartOffset() {
        return startOffset;
    }

    public Integer getEndOffset() {
        return endOffset;
    }

    public int getIndex() {
        return index;
    }

    public boolean isProcessed() {
        return processingStatus == ChunkProcessingStatus.COMPLETED;
    }

    public void setProcessed(boolean processed) {
        this.processingStatus = processed ? ChunkProcessingStatus.COMPLETED : ChunkProcessingStatus.PENDING;
    }

    public ChunkProcessingStatus getProcessingStatus() {
        return processingStatus;
    }

    public float[] getEmbedding() {
        return embedding;
    }

    public void setEmbedding(float[] embedding) {
        this.embedding = embedding;
    }
}
