package com.kairos.module.context_engine.domain.port.repository;

import com.kairos.module.context_engine.domain.model.content.mention.ConceptMention;

import java.util.List;
import java.util.UUID;

public interface ConceptMentionRepository {

    /** Replaces the mentions of the chunk, so processing it again does not repeat them. */
    void replaceAll(UUID chunkId, List<ConceptMention> mentions);
}
