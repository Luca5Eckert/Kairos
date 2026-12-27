package com.kairos.module.context_engine.domain.model.history;

import com.kairos.module.context_engine.domain.model.content.Chunk;
import com.kairos.module.context_engine.domain.model.content.Source;
import com.kairos.module.context_engine.domain.model.knowledge.KnowledgeTriple;
import com.kairos.module.context_engine.domain.model.knowledge.Passage;
import com.kairos.module.context_engine.domain.model.retrieval.ranking.RankedChunk;
import com.kairos.module.context_engine.domain.model.retrieval.seed.GraphSeed;
import com.kairos.module.context_engine.domain.model.retrieval.source.RetrievalSource;
import com.kairos.module.context_engine.domain.model.retrieval.path.PathStep;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kairos.module.context_engine.domain.model.retrieval.source.RetrievalMode;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class AnswerSnapshotTest {

    @Test
    void capturesSelfContainedRetrievalDataWithoutEmbeddingsOrSourceDocuments() {
        UUID sourceId = UUID.randomUUID();
        UUID chunkId = UUID.randomUUID();
        Chunk chunk = Chunk.create(chunkId, new Source(sourceId, "Title", "Full source document", UUID.randomUUID()),
                "Selected passage", 0, true, new float[]{0.1f, 0.2f});
        RankedChunk rankedChunk = new RankedChunk(chunk, 1, 0.89, RetrievalSource.HYBRID);
        KnowledgeTriple triple = KnowledgeTriple.create("Spring", "USES", "Postgres", Passage.fromChunkId(chunkId), 0.7);

        AnswerSnapshot snapshot = AnswerSnapshot.from(
                new AnswerSnapshot.RetrievalParameters(10, 30, 10, 20, 0.45, 0.85),
                RetrievalMode.GRAPH,
                List.of(GraphSeed.passage(chunkId, 0.91), GraphSeed.concept("Spring", 0.8)),
                List.of(rankedChunk), Map.of(chunkId, 0.91), List.of(triple),
                List.of(new PathStep("Spring", "USES", "Postgres", false, chunkId)));

        assertThat(snapshot.rankedPassages()).singleElement().satisfies(passage -> {
            assertThat(passage.chunkId()).isEqualTo(chunkId);
            assertThat(passage.sourceId()).isEqualTo(sourceId);
            assertThat(passage.content()).isEqualTo("Selected passage");
            assertThat(passage.denseScore()).isEqualTo(0.91);
            assertThat(passage.graphScore()).isEqualTo(0.89);
            assertThat(passage.retrievalSource()).isEqualTo("HYBRID");
            assertThat(passage.sourceTitle()).isEqualTo("Title");
            assertThat(passage.chunkIndex()).isZero();
        });
        assertThat(snapshot.seeds()).extracting(AnswerSnapshot.GraphSeedSnapshot::type).containsExactly("PASSAGE", "CONCEPT");
        assertThat(snapshot.activatedTriples()).singleElement()
                .extracting(AnswerSnapshot.ActivatedTripleSnapshot::chunkId,
                        AnswerSnapshot.ActivatedTripleSnapshot::structuralWeight)
                .containsExactly(chunkId, 0.7);
    }

    @Test
    void readsSnapshotsOfVersion1() throws Exception {
        AnswerSnapshot snapshot = new ObjectMapper().readValue("""
                {
                  "retrievalVersion": "hipporag-2",
                  "parameters": {"semanticAnchorLimit": 10, "tripleCandidateLimit": 30, "recognitionSeedLimit": 10,
                                 "graphPassageLimit": 20, "seedMinScore": 0.45, "seedRelativeThreshold": 0.85},
                  "seeds": [],
                  "rankedPassages": [{"chunkId": "00000000-0000-0000-0000-000000000001",
                                      "sourceId": "00000000-0000-0000-0000-000000000002",
                                      "content": "Old passage", "rank": 1, "finalScore": 0.9, "denseScore": null,
                                      "graphScore": 0.9, "retrievalSource": "GRAPH"}],
                  "activatedTriples": []
                }
                """, AnswerSnapshot.class);

        assertThat(snapshot.path()).isEmpty();
        assertThat(snapshot.retrievalMode()).isNull();
        assertThat(snapshot.rankedPassages().getFirst().content()).isEqualTo("Old passage");
        assertThat(snapshot.rankedPassages().getFirst().sourceTitle()).isNull();
        assertThat(snapshot.rankedPassages().getFirst().chunkIndex()).isNull();
    }
}
