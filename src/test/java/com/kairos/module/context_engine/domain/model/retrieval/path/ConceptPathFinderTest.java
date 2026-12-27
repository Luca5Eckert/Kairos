package com.kairos.module.context_engine.domain.model.retrieval.path;

import com.kairos.module.context_engine.domain.model.knowledge.KnowledgeTriple;
import com.kairos.module.context_engine.domain.model.knowledge.Passage;
import com.kairos.module.context_engine.domain.model.retrieval.seed.GraphSeed;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

class ConceptPathFinderTest {

    private final UUID chunkId = UUID.randomUUID();

    @Test
    void ordersTheStepsAndMarksTheOnesReadAgainstTheRelation() {
        List<PathStep> path = ConceptPathFinder.find(
                List.of(GraphSeed.concept("outbox", 0.9), GraphSeed.concept("kafka", 0.8)),
                List.of(triple("kafka", "RECEIVES_FROM", "relay"), triple("outbox", "FEEDS", "relay"))
        );

        assertThat(path).containsExactly(
                new PathStep("outbox", "FEEDS", "relay", false, chunkId),
                new PathStep("relay", "RECEIVES_FROM", "kafka", true, chunkId)
        );
    }

    @Test
    void prefersTheHeaviestPairOverAShorterPath() {
        List<PathStep> path = ConceptPathFinder.find(
                List.of(GraphSeed.concept("a", 0.9), GraphSeed.concept("c", 0.8), GraphSeed.concept("d", 0.5)),
                List.of(triple("a", "R", "b"), triple("b", "R", "c"), triple("a", "R", "d"))
        );

        assertThat(path).extracting(PathStep::to).containsExactly("b", "c");
    }

    @Test
    void usesTheShortestPathBetweenTheSameConcepts() {
        List<PathStep> path = ConceptPathFinder.find(
                List.of(GraphSeed.concept("a", 0.9), GraphSeed.concept("c", 0.9)),
                List.of(triple("a", "R", "b"), triple("b", "R", "c"), triple("a", "DIRECT", "c"))
        );

        assertThat(path).extracting(PathStep::predicate).containsExactly("DIRECT");
    }

    @Test
    void isEmptyWhenTheConceptsAreNotConnected() {
        List<GraphSeed> seeds = List.of(GraphSeed.concept("a", 0.9), GraphSeed.concept("d", 0.9));

        assertThat(ConceptPathFinder.find(seeds, List.of(triple("a", "R", "b"), triple("c", "R", "d")))).isEmpty();
        assertThat(ConceptPathFinder.find(seeds, List.of())).isEmpty();
        assertThat(ConceptPathFinder.find(List.of(GraphSeed.passage(chunkId, 0.9)),
                List.of(triple("a", "R", "b")))).isEmpty();
    }

    @Test
    void ignoresPathsLongerThanTheMaximum() {
        List<KnowledgeTriple> chain = IntStream.rangeClosed(0, ConceptPathFinder.MAX_STEPS)
                .mapToObj(index -> triple("c" + index, "R", "c" + (index + 1)))
                .toList();

        assertThat(ConceptPathFinder.find(
                List.of(GraphSeed.concept("c0", 0.9), GraphSeed.concept("c6", 0.9)), chain)).isEmpty();
        assertThat(ConceptPathFinder.find(
                List.of(GraphSeed.concept("c0", 0.9), GraphSeed.concept("c5", 0.9)), chain)).hasSize(5);
    }

    private KnowledgeTriple triple(String subject, String predicate, String object) {
        return KnowledgeTriple.create(subject, predicate, object, Passage.fromChunkId(chunkId), 1.0);
    }
}
