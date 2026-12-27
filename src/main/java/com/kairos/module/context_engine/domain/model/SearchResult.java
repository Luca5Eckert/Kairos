package com.kairos.module.context_engine.domain.model;

import com.kairos.module.context_engine.domain.model.knowledge.KnowledgeTriple;
import com.kairos.module.context_engine.domain.model.retrieval.path.PathStep;
import com.kairos.module.context_engine.domain.model.retrieval.ranking.RankedChunk;
import com.kairos.module.context_engine.domain.model.retrieval.source.RetrievalMode;

import java.util.List;
import java.util.UUID;

/**
 * @param mode       how the search was executed
 * @param path       path between the concepts of the question, empty when there is none
 * @param questionId question stored in the history, null before the result is saved
 * @param answerId   answer stored in the history, null before the result is saved
 */
public record SearchResult(
        List<RankedChunk> chunks,
        List<KnowledgeTriple> knowledgeTriples,
        List<PathStep> path,
        RetrievalMode mode,
        UUID questionId,
        UUID answerId
) {

    public static SearchResult from(List<KnowledgeTriple> triples, List<RankedChunk> expandedContext) {
        return from(triples, expandedContext, List.of());
    }

    /** Result ranked only by the vector search. It has no triples, because the graph did not take part in it. */
    public static SearchResult dense(List<RankedChunk> chunks, RetrievalMode mode) {
        return new SearchResult(chunks, List.of(), List.of(), mode, null, null);
    }

    public static SearchResult from(List<KnowledgeTriple> triples, List<RankedChunk> expandedContext, List<PathStep> path) {
        return new SearchResult(expandedContext, triples, path, RetrievalMode.GRAPH, null, null);
    }

    public static SearchResult empty() {
        return dense(List.of(), RetrievalMode.NO_CANDIDATES);
    }

    public SearchResult savedAs(UUID questionId, UUID answerId) {
        return new SearchResult(chunks, knowledgeTriples, path, mode, questionId, answerId);
    }
}
