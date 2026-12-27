package com.kairos.module.context_engine.infrastructure.relational.entity;

import com.kairos.module.context_engine.domain.model.content.mention.ConceptMention;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.UUID;

@Entity
@Table(name = "concept_mentions")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ConceptMentionEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "chunk_id", nullable = false)
    private UUID chunkId;

    @Column(nullable = false, columnDefinition = "text")
    private String concept;

    @Column(name = "start_offset", nullable = false)
    private int startOffset;

    @Column(name = "end_offset", nullable = false)
    private int endOffset;

    public static ConceptMentionEntity of(UUID chunkId, ConceptMention mention) {
        ConceptMentionEntity entity = new ConceptMentionEntity();
        entity.chunkId = chunkId;
        entity.concept = mention.concept();
        entity.startOffset = mention.startOffset();
        entity.endOffset = mention.endOffset();
        return entity;
    }
}
