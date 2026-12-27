package com.kairos.module.context_engine.infrastructure.relational.repository.knowledge;

import com.kairos.module.context_engine.infrastructure.relational.entity.TripleEntity;
import com.kairos.module.context_engine.infrastructure.relational.projection.ConceptLinkProjection;
import com.kairos.module.context_engine.infrastructure.relational.projection.ConceptSuggestionProjection;
import com.kairos.module.context_engine.infrastructure.relational.projection.RelatedSourceProjection;
import com.kairos.module.context_engine.infrastructure.relational.projection.SuggestionProjection;
import com.kairos.module.context_engine.infrastructure.relational.projection.ConceptMentionProjection;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

/** Read-only queries over the {@code concept_links} and {@code source_concepts} views. */
public interface JpaKnowledgeReadRepository extends Repository<TripleEntity, String> {

    @Query(value = """
            SELECT DISTINCT subject, predicate, object, source_id AS sourceId
            FROM concept_links
            WHERE user_id = :userId
            ORDER BY subject, predicate, object, source_id
            """, nativeQuery = true)
    List<ConceptLinkProjection> findConceptLinks(@Param("userId") UUID userId);

    @Query(value = """
            SELECT l.subject, l.predicate, l.object,
                   l.chunk_id AS chunkId, c.content,
                   l.source_id AS sourceId, l.source_title AS sourceTitle
            FROM concept_links l
            JOIN chunks c ON c.id = l.chunk_id
            WHERE l.user_id = :userId
              AND lower(btrim(:concept)) IN (lower(l.subject), lower(l.object))
            ORDER BY l.source_title, l.source_id, l.chunk_index
            """, nativeQuery = true)
    List<ConceptLinkProjection> findConceptCitations(@Param("userId") UUID userId, @Param("concept") String concept);

    @Query(value = """
            SELECT chunk_id AS chunkId, subject, predicate, object
            FROM concept_links
            WHERE user_id = :userId
              AND source_id = :sourceId
            ORDER BY chunk_index, subject, predicate, object
            """, nativeQuery = true)
    List<ConceptLinkProjection> findRelationsBySourceId(@Param("userId") UUID userId, @Param("sourceId") UUID sourceId);

    @Query(value = """
            SELECT m.chunk_id AS chunkId, n.name AS concept,
                   m.start_offset AS startOffset, m.end_offset AS endOffset
            FROM concept_mentions m
            JOIN chunks c ON c.id = m.chunk_id
            JOIN sources s ON s.id = c.source_id
            JOIN concept_names n ON n.user_id = s.author_id AND n.concept_key = m.concept
            WHERE s.author_id = :userId
              AND s.id = :sourceId
            ORDER BY c.chunk_index, m.start_offset, m.end_offset, n.name
            """, nativeQuery = true)
    List<ConceptMentionProjection> findMentionsBySourceId(@Param("userId") UUID userId, @Param("sourceId") UUID sourceId);

    @Query(value = """
            WITH owned AS MATERIALIZED (
                SELECT source_id, source_title, concept
                FROM source_concepts
                WHERE user_id = :userId
            )
            SELECT other.source_id AS sourceId, other.source_title AS sourceTitle, other.concept
            FROM owned mine
            JOIN owned other
              ON other.concept = mine.concept
             AND other.source_id <> mine.source_id
            WHERE mine.source_id = :sourceId
            ORDER BY other.source_title, other.source_id, other.concept
            """, nativeQuery = true)
    List<RelatedSourceProjection> findRelatedSources(@Param("userId") UUID userId, @Param("sourceId") UUID sourceId);

    @Query(value = """
            SELECT id, text
            FROM questions
            WHERE user_id = :userId
              AND strpos(unaccent(lower(text)), unaccent(lower(:text))) > 0
            ORDER BY strpos(unaccent(lower(text)), unaccent(lower(:text))) <> 1, created_at DESC, id
            LIMIT :limit
            """, nativeQuery = true)
    List<SuggestionProjection> findQuestions(@Param("userId") UUID userId, @Param("text") String text,
                                             @Param("limit") int limit);

    @Query(value = """
            SELECT concept, count(*) AS sourceCount
            FROM source_concepts
            WHERE user_id = :userId
              AND strpos(unaccent(lower(concept)), unaccent(lower(:text))) > 0
            GROUP BY concept
            ORDER BY strpos(unaccent(lower(concept)), unaccent(lower(:text))) <> 1, count(*) DESC, concept
            LIMIT :limit
            """, nativeQuery = true)
    List<ConceptSuggestionProjection> findConcepts(@Param("userId") UUID userId, @Param("text") String text,
                                                   @Param("limit") int limit);

    @Query(value = """
            SELECT id, title AS text
            FROM sources
            WHERE author_id = :userId
              AND strpos(unaccent(lower(title)), unaccent(lower(:text))) > 0
            ORDER BY strpos(unaccent(lower(title)), unaccent(lower(:text))) <> 1, created_at DESC, id
            LIMIT :limit
            """, nativeQuery = true)
    List<SuggestionProjection> findSources(@Param("userId") UUID userId, @Param("text") String text,
                                           @Param("limit") int limit);
}
