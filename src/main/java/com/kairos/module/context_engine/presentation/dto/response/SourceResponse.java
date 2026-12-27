package com.kairos.module.context_engine.presentation.dto.response;

import com.kairos.module.context_engine.domain.model.content.Chunk;
import com.kairos.module.context_engine.domain.model.content.ChunkProcessingStatus;
import com.kairos.module.context_engine.domain.model.content.reading.ChunkRelation;
import com.kairos.module.context_engine.domain.model.content.reading.RelatedSource;
import com.kairos.module.context_engine.domain.model.content.reading.SourceDetails;
import com.kairos.module.context_engine.domain.model.progress.SourceProcessingStatus;
import com.kairos.module.context_engine.domain.model.content.reading.ChunkMention;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record SourceResponse(
        UUID sourceId,
        String title,
        String content,
        Instant createdAt,
        SourceProcessingStatus status,
        List<SourceChunkResponse> chunks,
        List<RelatedSourceResponse> relatedSources
) {

    public static SourceResponse of(SourceDetails details) {
        return new SourceResponse(
                details.source().getId(),
                details.source().getTitle(),
                details.source().getContent(),
                details.source().getCreatedAt(),
                details.progress().status(),
                details.chunks().stream()
                        .map(chunk -> SourceChunkResponse.of(chunk, details.relationsOf(chunk), details.mentionsOf(chunk)))
                        .toList(),
                details.relatedSources().stream().map(RelatedSourceResponse::of).toList()
        );
    }

    public record SourceChunkResponse(
            UUID chunkId,
            int chunkIndex,
            String content,
            Integer startOffset,
            Integer endOffset,
            ChunkProcessingStatus status,
            List<KnowledgeTripleResponse> triples,
            List<MentionResponse> mentions
    ) {
        static SourceChunkResponse of(Chunk chunk, List<ChunkRelation> relations, List<ChunkMention> mentions) {
            return new SourceChunkResponse(
                    chunk.getId(),
                    chunk.getIndex(),
                    chunk.getContent(),
                    chunk.getStartOffset(),
                    chunk.getEndOffset(),
                    chunk.getProcessingStatus(),
                    relations.stream()
                            .map(relation -> new KnowledgeTripleResponse(
                                    relation.subject(), relation.predicate(), relation.object(), relation.chunkId()))
                            .toList(),
                    mentions.stream().map(MentionResponse::of).toList()
            );
        }
    }

    public record MentionResponse(String concept, int startOffset, int endOffset) {
        static MentionResponse of(ChunkMention mention) {
            return new MentionResponse(mention.concept(), mention.startOffset(), mention.endOffset());
        }
    }

    public record RelatedSourceResponse(UUID sourceId, String title, List<String> sharedConcepts) {
        static RelatedSourceResponse of(RelatedSource source) {
            return new RelatedSourceResponse(source.sourceId(), source.title(), source.sharedConcepts());
        }
    }
}
