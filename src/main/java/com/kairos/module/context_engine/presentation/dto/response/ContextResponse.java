package com.kairos.module.context_engine.presentation.dto.response;

import com.kairos.module.context_engine.domain.model.SearchResult;
import com.kairos.module.context_engine.domain.model.retrieval.source.RetrievalMode;

import java.util.List;
import java.util.UUID;

public record ContextResponse(
        List<KnowledgeTripleResponse> knowledgeGraph,
        List<ChunkContextResponse> chunkContexts,
        UUID questionId,
        UUID answerId,
        List<PathStepResponse> path,
        RetrievalMode retrievalMode
) {

    public static ContextResponse of(SearchResult result) {
        return new ContextResponse(
                result.knowledgeTriples().stream().map(KnowledgeTripleResponse::of).toList(),
                result.chunks().stream().map(ChunkContextResponse::of).toList(),
                result.questionId(),
                result.answerId(),
                result.path().stream().map(PathStepResponse::of).toList(),
                result.mode()
        );
    }
}
