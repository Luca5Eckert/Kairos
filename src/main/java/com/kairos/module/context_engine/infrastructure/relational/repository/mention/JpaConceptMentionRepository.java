package com.kairos.module.context_engine.infrastructure.relational.repository.mention;

import com.kairos.module.context_engine.infrastructure.relational.entity.ConceptMentionEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.UUID;

public interface JpaConceptMentionRepository extends JpaRepository<ConceptMentionEntity, UUID> {

    @Modifying(flushAutomatically = true)
    @Query("delete from ConceptMentionEntity mention where mention.chunkId = :chunkId")
    void deleteByChunkId(@Param("chunkId") UUID chunkId);
}
