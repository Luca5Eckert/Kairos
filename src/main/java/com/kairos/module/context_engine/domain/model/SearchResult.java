package com.kairos.module.context_engine.domain.model;

import com.kairos.module.context_engine.domain.model.knowledge.KnowledgeTriple;
import com.kairos.module.context_engine.domain.model.retrieval.path.PathStep;
import com.kairos.module.context_engine.domain.model.retrieval.ranking.RankedChunk;

import java.util.List;
import java.util.UUID;

/**
 * @param path       path between the concepts of the question, empty when there is none
 * @param questionId question stored in the history, null before the result is saved
 * @param answerId   answer stored in the history, null before the result is saved
 */
public record SearchResult(
        List<RankedChunk> chunks,
        List<KnowledgeTriple> knowledgeTriples,
        List<PathStep> path,
        UUID questionId,
        UUID answerId
) {

    public static SearchResult from(List<KnowledgeTriple> triples, List<RankedChunk> expandedContext) {
        return from(triples, expandedContext, List.of());
    }

    public static SearchResult from(List<KnowledgeTriple> triples, List<RankedChunk> expandedContext, List<PathStep> path) {
        return new SearchResult(expandedContext, triples, path, null, null);
    }

    public static SearchResult empty() {
        return from(List.of(), List.of());
    }

    public SearchResult savedAs(UUID questionId, UUID answerId) {
        return new SearchResult(chunks, knowledgeTriples, path, questionId, answerId);
    }
}
