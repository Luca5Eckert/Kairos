package com.kairos.module.context_engine.presentation.dto.response;

import com.kairos.module.context_engine.domain.model.retrieval.ranking.RankedChunk;
import com.kairos.module.context_engine.domain.model.retrieval.source.RetrievalSource;
import com.kairos.module.context_engine.domain.model.content.Chunk;

import java.util.UUID;

public record ChunkContextResponse(
        UUID chunkId,
        String content,
        int rank,
        double score,
        RetrievalSource source,
        UUID sourceId,
        String sourceTitle,
        int chunkIndex,
        Integer startOffset,
        Integer endOffset
) {

    public static ChunkContextResponse of(RankedChunk rankedChunk) {
        Chunk chunk = rankedChunk.chunk();
        return new ChunkContextResponse(
                chunk.getId(),
                chunk.getContent(),
                rankedChunk.rank(),
                rankedChunk.score(),
                rankedChunk.source(),
                chunk.getSource().getId(),
                chunk.getSource().getTitle(),
                chunk.getIndex(),
                chunk.getStartOffset(),
                chunk.getEndOffset()
        );
    }
}
