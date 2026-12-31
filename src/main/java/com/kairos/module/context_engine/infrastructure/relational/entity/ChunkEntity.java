package com.kairos.module.context_engine.infrastructure.relational.entity;

import com.kairos.module.context_engine.domain.model.content.Chunk;
import com.kairos.module.context_engine.domain.model.content.ChunkProcessingStatus;
import com.kairos.module.context_engine.domain.model.content.retry.ChunkFailureCode;
import com.kairos.module.context_engine.domain.model.content.retry.ChunkRetryState;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Array;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "chunks")
@Getter
@Setter
@NoArgsConstructor
public class ChunkEntity {

    @Id
    @Column(nullable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "source_id", nullable = false)
    private SourceEntity source;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String content;

    @Column(name = "chunk_index", nullable = false)
    private int index;

    @Enumerated(EnumType.STRING)
    @Column(name = "processing_status", nullable = false)
    private ChunkProcessingStatus processingStatus;

    @JdbcTypeCode(SqlTypes.VECTOR)
    @Array(length = 384)
    private float[] embedding;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "start_offset")
    private Integer startOffset;

    @Column(name = "end_offset")
    private Integer endOffset;

    @Column(name = "failed_attempts", nullable = false)
    private int failedAttempts;

    @Column(name = "last_failed_at")
    private Instant lastFailedAt;

    @Column(name = "next_retry_at")
    private Instant nextRetryAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "failure_code")
    private ChunkFailureCode failureCode;

    public ChunkEntity(UUID id, SourceEntity source, String content, int index,
                       ChunkProcessingStatus processingStatus, float[] embedding) {
        this.id = id;
        this.source = source;
        this.content = content;
        this.index = index;
        this.processingStatus = processingStatus;
        this.embedding = embedding;
        this.updatedAt = Instant.now();
    }

    public static ChunkEntity create(Chunk chunk) {
        ChunkEntity entity = new ChunkEntity(
                chunk.getId(),
                new SourceEntity(chunk.getSource().getId()),
                chunk.getContent(),
                chunk.getIndex(),
                chunk.getProcessingStatus(),
                chunk.getEmbedding()
        );
        entity.startOffset = chunk.getStartOffset();
        entity.endOffset = chunk.getEndOffset();
        ChunkRetryState retryState = chunk.getRetryState();
        entity.failedAttempts = retryState.failedAttempts();
        entity.lastFailedAt = retryState.lastFailedAt();
        entity.nextRetryAt = retryState.nextRetryAt();
        entity.failureCode = retryState.failureCode();
        return entity;
    }

    public Chunk toDomain() {
        return new Chunk(
                id,
                source.toDomain(),
                content,
                index,
                processingStatus,
                embedding,
                startOffset,
                endOffset,
                new ChunkRetryState(failedAttempts, lastFailedAt, nextRetryAt, failureCode)
        );
    }
}
