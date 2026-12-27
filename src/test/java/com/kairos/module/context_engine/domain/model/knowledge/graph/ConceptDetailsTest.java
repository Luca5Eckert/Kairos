package com.kairos.module.context_engine.domain.model.knowledge.graph;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

class ConceptDetailsTest {

    private final UUID firstSource = UUID.randomUUID();
    private final UUID secondSource = UUID.randomUUID();

    @Test
    void splitsRelationsByDirectionAndKeepsOneCitationOfEach() {
        ConceptCitation first = citation("kafka", "USES", "partition", firstSource);
        ConceptCitation repeated = citation("kafka", "USES", "partition", secondSource);
        ConceptCitation single = citation("kafka", "STORES", "event", firstSource);
        ConceptCitation incoming = citation("outbox", "FEEDS", "kafka", firstSource);

        ConceptDetails details = ConceptDetails.from("kafka", List.of(single, first, repeated, incoming));

        assertThat(details.sourceCount()).isEqualTo(2);
        assertThat(details.outgoing()).containsExactly(
                new ConceptDetails.Relation("USES", "partition", 2, first),
                new ConceptDetails.Relation("STORES", "event", 1, single)
        );
        assertThat(details.incoming()).containsExactly(new ConceptDetails.Relation("FEEDS", "outbox", 1, incoming));
    }

    @Test
    void ignoresTheCaseOfTheNameAndReturnsTheSpellingOfTheSources() {
        ConceptDetails details = ConceptDetails.from("kafka", List.of(citation("Kafka", "usa", "log", firstSource)));

        assertThat(details.name()).isEqualTo("Kafka");
        assertThat(details.outgoingCount()).isEqualTo(1);
    }

    @Test
    void limitsTheRelationsButKeepsTheTotal() {
        List<ConceptCitation> citations = IntStream.rangeClosed(0, ConceptDetails.MAX_RELATIONS)
                .mapToObj(index -> citation("kafka", "USES", "concept " + index, firstSource))
                .toList();

        ConceptDetails details = ConceptDetails.from("kafka", citations);

        assertThat(details.outgoing()).hasSize(ConceptDetails.MAX_RELATIONS);
        assertThat(details.outgoingCount()).isEqualTo(ConceptDetails.MAX_RELATIONS + 1);
        assertThat(details.incomingCount()).isZero();
    }

    private ConceptCitation citation(String subject, String predicate, String object, UUID sourceId) {
        return new ConceptCitation(subject, predicate, object, UUID.randomUUID(), "content", sourceId, "title");
    }
}
