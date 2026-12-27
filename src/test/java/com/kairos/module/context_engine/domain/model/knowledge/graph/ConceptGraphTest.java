package com.kairos.module.context_engine.domain.model.knowledge.graph;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ConceptGraphTest {

    private static final UUID FIRST = UUID.randomUUID();
    private static final UUID SECOND = UUID.randomUUID();

    private static final List<ConceptLink> LINKS = List.of(
            new ConceptLink("a", "USES", "b", FIRST),
            new ConceptLink("a", "USES", "b", SECOND),
            new ConceptLink("b", "USES", "c", FIRST),
            new ConceptLink("c", "USES", "d", FIRST),
            new ConceptLink("b", "EXTENDS", "a", SECOND)
    );

    @Test
    void countsNeighborsAndSourcesOfEachConcept() {
        ConceptGraph graph = ConceptGraph.from(LINKS, GraphFilter.of(null, null, null, null, null));

        assertThat(graph.nodes()).containsExactly(
                new ConceptGraph.Node("b", 2, 2),
                new ConceptGraph.Node("c", 2, 1),
                new ConceptGraph.Node("a", 1, 2),
                new ConceptGraph.Node("d", 1, 1)
        );
        assertThat(graph.edges()).contains(new ConceptGraph.Edge("a", "USES", "b", 2)).hasSize(4);
        assertThat(graph.truncated()).isFalse();
    }

    @Test
    void keepsOnlyTheConceptsWithinTheDepth() {
        assertThat(concepts(GraphFilter.of(null, "D ", null, null, null))).containsExactly("d", "c");
        assertThat(concepts(GraphFilter.of(null, "d", 2, null, null))).containsExactly("d", "c", "b");
        assertThat(concepts(GraphFilter.of(null, "unknown", 2, null, null))).isEmpty();
    }

    @Test
    void findsTheCenterIgnoringCaseAndKeepsItsSpelling() {
        ConceptGraph graph = ConceptGraph.from(
                List.of(new ConceptLink("Kafka", "usa", "log", FIRST)), GraphFilter.of(null, "KAFKA", null, null, null));

        assertThat(graph.nodes()).extracting(ConceptGraph.Node::concept).containsExactly("Kafka", "log");
    }

    @Test
    void filtersByDegreeAndSource() {
        assertThat(concepts(GraphFilter.of(2, null, null, null, null))).containsExactly("b", "c");
        assertThat(concepts(GraphFilter.of(null, null, null, SECOND, null))).containsExactly("a", "b");
    }

    @Test
    void tellsWhenTheLimitLeavesConceptsOut() {
        ConceptGraph graph = ConceptGraph.from(LINKS, GraphFilter.of(null, null, null, null, 2));

        assertThat(graph.nodes()).extracting(ConceptGraph.Node::concept).containsExactly("b", "c");
        assertThat(graph.edges()).containsExactly(new ConceptGraph.Edge("b", "USES", "c", 1));
        assertThat(graph.totalConcepts()).isEqualTo(4);
        assertThat(graph.truncated()).isTrue();
    }

    @Test
    void keepsTheGraphConnectedToTheCenter() {
        List<ConceptLink> links = List.of(
                new ConceptLink("center", "USES", "bridge", FIRST),
                new ConceptLink("bridge", "USES", "hub", FIRST),
                new ConceptLink("hub", "USES", "x", FIRST),
                new ConceptLink("hub", "USES", "y", FIRST)
        );

        ConceptGraph limited = ConceptGraph.from(links, GraphFilter.of(null, "center", 2, null, 2));
        ConceptGraph filtered = ConceptGraph.from(links, GraphFilter.of(3, "center", 2, null, null));

        assertThat(limited.nodes()).extracting(ConceptGraph.Node::concept).containsExactly("center", "bridge");
        assertThat(limited.edges()).hasSize(1);
        assertThat(filtered.nodes()).extracting(ConceptGraph.Node::concept).containsExactly("center");
    }

    @Test
    void rejectsInvalidFilters() {
        assertThatThrownBy(() -> GraphFilter.of(-1, null, null, null, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> GraphFilter.of(null, "a", 4, null, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> GraphFilter.of(null, null, null, null, 0)).isInstanceOf(IllegalArgumentException.class);
    }

    private List<String> concepts(GraphFilter filter) {
        return ConceptGraph.from(LINKS, filter).nodes().stream().map(ConceptGraph.Node::concept).toList();
    }
}
