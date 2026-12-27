package com.kairos.module.context_engine.infrastructure.relational.repository.knowledge;

import com.kairos.module.context_engine.domain.model.content.reading.ChunkRelation;
import com.kairos.module.context_engine.domain.model.content.reading.RelatedSource;
import com.kairos.module.context_engine.domain.model.knowledge.graph.ConceptCitation;
import com.kairos.module.context_engine.domain.model.knowledge.graph.ConceptLink;
import com.kairos.module.context_engine.domain.model.suggestion.Suggestions;
import com.kairos.module.context_engine.domain.model.suggestion.Suggestions.ConceptSuggestion;
import com.kairos.module.context_engine.domain.model.suggestion.Suggestions.QuestionSuggestion;
import com.kairos.module.context_engine.domain.model.suggestion.Suggestions.SourceSuggestion;
import com.kairos.module.context_engine.domain.port.repository.KnowledgeReadRepository;
import com.kairos.module.context_engine.infrastructure.relational.projection.RelatedSourceProjection;
import com.kairos.module.context_engine.domain.model.content.reading.ChunkMention;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Repository
@RequiredArgsConstructor
public class SpringKnowledgeReadRepositoryAdapter implements KnowledgeReadRepository {

    private final JpaKnowledgeReadRepository repository;

    @Override
    public List<ConceptLink> findConceptLinks(UUID userId) {
        return repository.findConceptLinks(userId).stream()
                .map(link -> new ConceptLink(link.getSubject(), link.getPredicate(), link.getObject(), link.getSourceId()))
                .toList();
    }

    @Override
    public List<ConceptCitation> findConceptCitations(UUID userId, String concept) {
        return repository.findConceptCitations(userId, concept).stream()
                .map(link -> new ConceptCitation(link.getSubject(), link.getPredicate(), link.getObject(),
                        link.getChunkId(), link.getContent(), link.getSourceId(), link.getSourceTitle()))
                .toList();
    }

    @Override
    public List<ChunkRelation> findRelationsBySourceId(UUID userId, UUID sourceId) {
        return repository.findRelationsBySourceId(userId, sourceId).stream()
                .map(link -> new ChunkRelation(link.getChunkId(), link.getSubject(), link.getPredicate(), link.getObject()))
                .distinct()
                .toList();
    }

    @Override
    public List<ChunkMention> findMentionsBySourceId(UUID userId, UUID sourceId) {
        return repository.findMentionsBySourceId(userId, sourceId).stream()
                .map(mention -> new ChunkMention(mention.getChunkId(), mention.getConcept(),
                        mention.getStartOffset(), mention.getEndOffset()))
                .toList();
    }

    @Override
    public List<RelatedSource> findRelatedSources(UUID userId, UUID sourceId, int limit) {
        Map<UUID, List<RelatedSourceProjection>> conceptsBySource = repository.findRelatedSources(userId, sourceId)
                .stream()
                .collect(Collectors.groupingBy(RelatedSourceProjection::getSourceId, LinkedHashMap::new,
                        Collectors.toList()));

        return conceptsBySource.values().stream()
                .map(concepts -> new RelatedSource(
                        concepts.getFirst().getSourceId(),
                        concepts.getFirst().getSourceTitle(),
                        concepts.stream().map(RelatedSourceProjection::getConcept).toList()
                ))
                .sorted(Comparator.comparingInt((RelatedSource source) -> source.sharedConcepts().size()).reversed())
                .limit(limit)
                .toList();
    }

    @Override
    public Suggestions findSuggestions(UUID userId, String text, int limit) {
        return new Suggestions(
                repository.findQuestions(userId, text, limit).stream()
                        .map(question -> new QuestionSuggestion(question.getId(), question.getText()))
                        .toList(),
                repository.findConcepts(userId, text, limit).stream()
                        .map(concept -> new ConceptSuggestion(concept.getConcept(), concept.getSourceCount().intValue()))
                        .toList(),
                repository.findSources(userId, text, limit).stream()
                        .map(source -> new SourceSuggestion(source.getId(), source.getText()))
                        .toList()
        );
    }
}
