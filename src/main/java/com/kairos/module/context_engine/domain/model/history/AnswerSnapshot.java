package com.kairos.module.context_engine.domain.model.history;

import com.kairos.module.context_engine.domain.model.knowledge.KnowledgeTriple;
import com.kairos.module.context_engine.domain.model.retrieval.ranking.RankedChunk;
import com.kairos.module.context_engine.domain.model.retrieval.seed.ConceptSeedTarget;
import com.kairos.module.context_engine.domain.model.retrieval.seed.GraphSeed;
import com.kairos.module.context_engine.domain.model.retrieval.seed.PassageSeedTarget;
import com.kairos.module.context_engine.domain.model.retrieval.path.PathStep;
import com.kairos.module.context_engine.domain.model.retrieval.source.RetrievalMode;
import com.kairos.module.context_engine.domain.model.retrieval.source.RetrievalSource;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;

/**
 * Immutable, self-contained persistence representation of a retrieval execution.
 *
 * <p>Version 2 added the concept path and, in each passage, the source title and chunk index.
 * Snapshots of version 1 are read with an empty path and null in those passage fields.
 *
 * <p>Version 3 added the retrieval mode, null in the previous versions.
 */
public record AnswerSnapshot(
        String retrievalVersion,
        RetrievalParameters parameters,
        List<GraphSeedSnapshot> seeds,
        List<RankedPassageSnapshot> rankedPassages,
        List<ActivatedTripleSnapshot> activatedTriples,
        List<PathStepSnapshot> path,
        String retrievalMode
) {
    public static final int SCHEMA_VERSION = 3;

    public AnswerSnapshot {
        if (retrievalVersion == null || retrievalVersion.isBlank() || parameters == null
                || seeds == null || rankedPassages == null || activatedTriples == null) {
            throw new IllegalArgumentException("Answer snapshot fields are required");
        }
        seeds = List.copyOf(seeds);
        rankedPassages = List.copyOf(rankedPassages);
        activatedTriples = List.copyOf(activatedTriples);
        path = path == null ? List.of() : List.copyOf(path);
    }

    public static AnswerSnapshot from(
            RetrievalParameters parameters,
            RetrievalMode retrievalMode,
            List<GraphSeed> seeds,
            List<RankedChunk> rankedChunks,
            Map<UUID, Double> denseScores,
            List<KnowledgeTriple> activatedTriples,
            List<PathStep> path
    ) {
        return new AnswerSnapshot(
                "hipporag-2",
                parameters,
                IntStream.range(0, seeds.size()).mapToObj(index -> GraphSeedSnapshot.from(seeds.get(index), index)).toList(),
                rankedChunks.stream().map(chunk -> RankedPassageSnapshot.from(chunk, denseScores.get(chunk.chunk().getId()))).toList(),
                IntStream.range(0, activatedTriples.size())
                        .mapToObj(index -> ActivatedTripleSnapshot.from(activatedTriples.get(index), index)).toList(),
                path.stream().map(PathStepSnapshot::from).toList(),
                retrievalMode.name()
        );
    }

    public record RetrievalParameters(int semanticAnchorLimit, int tripleCandidateLimit, int recognitionSeedLimit,
                                      int graphPassageLimit, double seedMinScore, double seedRelativeThreshold) { }

    public record GraphSeedSnapshot(String type, UUID chunkId, String concept, double weight, int order) {
        static GraphSeedSnapshot from(GraphSeed seed, int order) {
            UUID chunkId = seed.target() instanceof PassageSeedTarget target ? target.chunkId() : null;
            String concept = seed.target() instanceof ConceptSeedTarget target ? target.concept().name() : null;
            return new GraphSeedSnapshot(seed.type().name(), chunkId, concept, seed.weight(), order);
        }
    }

    public record RankedPassageSnapshot(UUID chunkId, UUID sourceId, String content, int rank, double finalScore,
                                        Double denseScore, double graphScore, String retrievalSource,
                                        String sourceTitle, Integer chunkIndex) {
        static RankedPassageSnapshot from(RankedChunk chunk, Double denseScore) {
            return new RankedPassageSnapshot(chunk.chunk().getId(), chunk.chunk().getSource().getId(),
                    chunk.chunk().getContent(), chunk.rank(), chunk.score(), denseScore,
                    chunk.source() == RetrievalSource.DENSE_FALLBACK ? 0 : chunk.score(), chunk.source().name(),
                    chunk.chunk().getSource().getTitle(), chunk.chunk().getIndex());
        }
    }

    public record ActivatedTripleSnapshot(String tripleKey, UUID chunkId, String subject, String predicate, String object,
                                          Double activationScore, double structuralWeight, int order) {
        static ActivatedTripleSnapshot from(KnowledgeTriple triple, int order) {
            return new ActivatedTripleSnapshot(null, triple.passage() == null ? null : triple.passage().chunkId(),
                    triple.subject().name(), triple.predicate(), triple.object().name(), null, triple.weight(), order);
        }
    }

    public record PathStepSnapshot(String from, String predicate, String to, boolean reversed, UUID chunkId) {
        static PathStepSnapshot from(PathStep step) {
            return new PathStepSnapshot(step.from(), step.predicate(), step.to(), step.reversed(), step.chunkId());
        }
    }
}
