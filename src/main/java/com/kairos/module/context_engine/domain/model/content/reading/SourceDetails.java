package com.kairos.module.context_engine.domain.model.content.reading;

import com.kairos.module.context_engine.domain.model.content.Chunk;
import com.kairos.module.context_engine.domain.model.content.Source;
import com.kairos.module.context_engine.domain.model.progress.SourceProgressUpload;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/** A source with what was extracted from it so far. */
public record SourceDetails(
        SourceProgressUpload progress,
        List<Chunk> chunks,
        Map<UUID, List<ChunkRelation>> relationsByChunk,
        Map<UUID, List<ChunkMention>> mentionsByChunk,
        List<RelatedSource> relatedSources
) {

    public static SourceDetails from(Source source, List<Chunk> chunks, List<ChunkRelation> relations,
                                     List<ChunkMention> mentions, List<RelatedSource> relatedSources) {
        return new SourceDetails(
                SourceProgressUpload.of(source, chunks),
                chunks.stream().sorted(Comparator.comparingInt(Chunk::getIndex)).toList(),
                relations.stream().collect(Collectors.groupingBy(ChunkRelation::chunkId)),
                mentions.stream().collect(Collectors.groupingBy(ChunkMention::chunkId)),
                relatedSources
        );
    }

    public Source source() {
        return progress.source();
    }

    public List<ChunkRelation> relationsOf(Chunk chunk) {
        return relationsByChunk.getOrDefault(chunk.getId(), List.of());
    }

    public List<ChunkMention> mentionsOf(Chunk chunk) {
        return mentionsByChunk.getOrDefault(chunk.getId(), List.of());
    }
}
