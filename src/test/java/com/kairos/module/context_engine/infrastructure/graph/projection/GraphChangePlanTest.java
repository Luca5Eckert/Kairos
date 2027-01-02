package com.kairos.module.context_engine.infrastructure.graph.projection;

import com.kairos.module.context_engine.domain.model.knowledge.Concept;
import com.kairos.module.context_engine.domain.model.projection.ChunkProjection;
import com.kairos.module.context_engine.domain.model.projection.ElementChanges;
import com.kairos.module.context_engine.domain.model.projection.ProjectedTriple;
import com.kairos.module.context_engine.infrastructure.graph.projection.GraphState.ContainsState;
import com.kairos.module.context_engine.infrastructure.graph.projection.GraphState.PassageState;
import com.kairos.module.context_engine.infrastructure.graph.projection.GraphState.TripleState;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class GraphChangePlanTest {

    private static final UUID CHUNK_ID = UUID.randomUUID();
    private static final UUID USER_ID = UUID.randomUUID();
    private static final String CHUNK = CHUNK_ID.toString();
    private static final String USER = USER_ID.toString();

    private static final PassageState PASSAGE = new PassageState("p1", CHUNK, USER);
    private static final ContainsState CONTAINS_KAFKA = new ContainsState("c1", "p1", CHUNK, "kafka", USER, 1.0);
    private static final ContainsState CONTAINS_TOPIC = new ContainsState("c2", "p1", CHUNK, "topic", USER, 1.0);

    @Test
    void createsEverythingInAnEmptyGraph() {
        GraphChangePlan plan = plan(List.of(triple("Kafka", "topic", 0.7)), List.of(), List.of(), List.of());

        assertThat(plan.changes().passages()).isEqualTo(new ElementChanges(1, 0, 0));
        assertThat(plan.changes().contains()).isEqualTo(new ElementChanges(2, 0, 0));
        assertThat(plan.changes().triples()).isEqualTo(new ElementChanges(1, 0, 0));
        assertThat(plan.changes().unknownWeights()).isZero();
        assertThat(plan.conceptsToEnsure).containsExactlyInAnyOrder("kafka", "topic");
        assertThat(plan.triplesToCreate.getFirst())
                .containsEntry("subject", "kafka")
                .containsEntry("subjectName", "Kafka")
                .containsEntry("weight", 0.7)
                .containsEntry("userId", USER)
                .containsEntry("chunkId", CHUNK);
    }

    @Test
    void createsThePassageOfAChunkWithoutTriples() {
        GraphChangePlan plan = plan(List.of(), List.of(), List.of(), List.of());

        assertThat(plan.passagesToCreate).hasSize(1);
        assertThat(plan.conceptsToEnsure).isEmpty();
    }

    @Test
    void changesNothingWhenTheGraphMatches() {
        GraphChangePlan plan = plan(
                List.of(triple("Kafka", "topic", 0.7)),
                List.of(PASSAGE), List.of(CONTAINS_KAFKA, CONTAINS_TOPIC), List.of(current("t1", "kafka", 0.7)));

        assertThat(plan.changes().isEmpty()).isTrue();
    }

    @Test
    void removesRepeatedAndUnexpectedElements() {
        GraphChangePlan plan = plan(
                List.of(triple("Kafka", "topic", 0.7)),
                List.of(PASSAGE, new PassageState("p2", CHUNK, USER)),
                List.of(CONTAINS_KAFKA, CONTAINS_TOPIC,
                        new ContainsState("c3", "p1", CHUNK, "kafka", USER, 1.0),
                        new ContainsState("c4", "p1", CHUNK, "other", USER, 1.0),
                        new ContainsState("c5", "p2", CHUNK, "topic", USER, 1.0)),
                List.of(current("t1", "kafka", 0.7), current("t2", "kafka", 0.7), current("t3", "other", 0.7)));

        assertThat(plan.passagesToRemove).containsExactly("p2");
        assertThat(plan.relationshipsToRemove).containsExactlyInAnyOrder("c3", "c4", "c5", "t2", "t3");
        assertThat(plan.changes().contains()).isEqualTo(new ElementChanges(0, 0, 3));
        assertThat(plan.changes().triples()).isEqualTo(new ElementChanges(0, 0, 2));
    }

    @Test
    void fixesTheOwnerAndTheValues() {
        String other = UUID.randomUUID().toString();
        GraphChangePlan plan = plan(
                List.of(triple("Kafka", "topic", 0.7)),
                List.of(new PassageState("p1", CHUNK, other)),
                List.of(new ContainsState("c1", "p1", CHUNK, "kafka", other, 1.0),
                        new ContainsState("c2", "p1", CHUNK, "topic", USER, 0.3)),
                List.of(current("t1", "kafka", 0.2)));

        assertThat(plan.changes().passages()).isEqualTo(new ElementChanges(0, 1, 0));
        assertThat(plan.changes().contains()).isEqualTo(new ElementChanges(1, 1, 1));
        assertThat(plan.triplesToUpdate).singleElement()
                .satisfies(row -> assertThat(row).containsEntry("weight", 0.7));
    }

    @Test
    void keepsTheWeightOfTheGraphWhenPostgresDoesNotKnowIt() {
        ProjectedTriple unknown = triple("Kafka", "topic", null);
        List<ContainsState> contains = List.of(CONTAINS_KAFKA, CONTAINS_TOPIC);

        assertThat(plan(List.of(unknown), List.of(PASSAGE), contains, List.of(current("t1", "kafka", 0.4)))
                .changes().isEmpty()).isTrue();

        GraphChangePlan oldSpelling =
                plan(List.of(unknown), List.of(PASSAGE), contains, List.of(current("t1", "Kafka", 0.4)));
        assertThat(oldSpelling.relationshipsToRemove).containsExactly("t1");
        assertThat(oldSpelling.triplesToCreate.getFirst()).containsEntry("weight", 0.4);
        assertThat(oldSpelling.changes().unknownWeights()).isZero();

        GraphChangePlan missing = plan(List.of(unknown), List.of(PASSAGE), contains, List.of());
        assertThat(missing.triplesToCreate.getFirst()).containsEntry("weight", 1.0);
        assertThat(missing.changes().unknownWeights()).isEqualTo(1);
    }

    @Test
    void acceptsAnySpellingThatDiffersOnlyInCase() {
        List<ProjectedTriple> spellings = List.of(triple("KAFKA", "topic", 0.9), triple("Kafka", "topic", 0.7));
        List<ContainsState> contains = List.of(CONTAINS_KAFKA, CONTAINS_TOPIC);

        assertThat(plan(spellings, List.of(PASSAGE), contains, List.of(current("t1", "kafka", 0.7)))
                .changes().isEmpty()).isTrue();
        assertThat(plan(spellings, List.of(PASSAGE), contains, List.of()).triplesToCreate).hasSize(1);
    }

    @Test
    void removesAllWhenNothingIsExpected() {
        GraphChangePlan plan = GraphChangePlan.create(List.of(), new GraphState(
                List.of(PASSAGE), List.of(CONTAINS_KAFKA), List.of(current("t1", "kafka", 0.7))));

        assertThat(plan.passagesToRemove).containsExactly("p1");
        assertThat(plan.relationshipsToRemove).containsExactlyInAnyOrder("c1", "t1");
        assertThat(plan.passagesToCreate).isEmpty();
    }

    private static GraphChangePlan plan(List<ProjectedTriple> expected, List<PassageState> passages,
                                        List<ContainsState> contains, List<TripleState> triples) {
        return GraphChangePlan.create(
                List.of(new ChunkProjection(CHUNK_ID, 0, USER_ID, expected, 0)),
                new GraphState(passages, contains, triples));
    }

    private static ProjectedTriple triple(String subject, String object, Double weight) {
        return new ProjectedTriple(Concept.create(subject), "has", Concept.create(object), weight);
    }

    private static TripleState current(String elementId, String subject, Double weight) {
        return new TripleState(elementId, CHUNK, subject, "has", "topic", USER, "Kafka", "topic", weight);
    }
}
