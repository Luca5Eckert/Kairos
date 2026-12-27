package com.kairos.module.context_engine.infrastructure.relational.entity;

import com.kairos.module.context_engine.domain.model.content.Source;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.time.Instant;

@Entity
@Table(name = "sources")
@Getter
@Setter
@NoArgsConstructor
public class SourceEntity {

    @Id
    @Column(nullable = false)
    private UUID id;

    @Column(nullable = false)
    private String title;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String content;

    @Column(name = "author_id", nullable = false)
    private UUID authorId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @OneToMany(mappedBy = "source", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<ChunkEntity> chunkEntities;

    public SourceEntity(UUID id) {
        this.id = id;
    }

    public SourceEntity(UUID sourceId, String title, String content) {
        this.id = sourceId;
        this.title = title;
        this.content = content;
        this.authorId = null;
        this.chunkEntities = new ArrayList<>();
    }

    public SourceEntity(UUID sourceId, String title, String content, UUID authorId) {
        this.id = sourceId;
        this.title = title;
        this.content = content;
        this.authorId = authorId;
        this.chunkEntities = new ArrayList<>();
    }

    public static SourceEntity of(Source source) {
        SourceEntity entity = new SourceEntity(
                source.getId(),
                source.getTitle(),
                source.getContent(),
                source.getAuthorId()
        );
        if (source.getCreatedAt() != null) {
            entity.createdAt = source.getCreatedAt();
        }
        return entity;
    }

    public Source toDomain() {
        return new Source(this.id, this.title, this.content, this.authorId, this.createdAt);
    }

}
