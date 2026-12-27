package com.kairos.module.context_engine.domain.port.repository;

import com.kairos.module.context_engine.domain.model.content.reading.ChunkRelation;
import com.kairos.module.context_engine.domain.model.content.reading.RelatedSource;
import com.kairos.module.context_engine.domain.model.knowledge.graph.ConceptCitation;
import com.kairos.module.context_engine.domain.model.knowledge.graph.ConceptLink;
import com.kairos.module.context_engine.domain.model.suggestion.Suggestions;
import com.kairos.module.context_engine.domain.model.content.reading.ChunkMention;

import java.util.List;
import java.util.UUID;

/** Reads the knowledge extracted from the sources of a user. Every query is limited to that user. */
public interface KnowledgeReadRepository {

    List<ConceptLink> findConceptLinks(UUID userId);

    /** Finds the relations that have the concept as subject or object, ignoring case. */
    List<ConceptCitation> findConceptCitations(UUID userId, String concept);

    List<ChunkRelation> findRelationsBySourceId(UUID userId, UUID sourceId);

    List<ChunkMention> findMentionsBySourceId(UUID userId, UUID sourceId);

    /** Finds other sources that cite the same concepts, starting with the ones that share more of them. */
    List<RelatedSource> findRelatedSources(UUID userId, UUID sourceId, int limit);

    /**
     * Finds questions, concepts and sources that contain the text, ignoring case and accents. Items that
     * start with the text come first.
     *
     * @param limit maximum number of items of each type
     */
    Suggestions findSuggestions(UUID userId, String text, int limit);
}
