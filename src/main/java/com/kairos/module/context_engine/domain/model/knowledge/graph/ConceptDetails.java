package com.kairos.module.context_engine.domain.model.knowledge.graph;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Relations of a concept, split by direction and ordered by the number of sources that support them.
 *
 * @param outgoingCount number of outgoing relations, including those left out by the limit
 * @param incomingCount number of incoming relations, including those left out by the limit
 */
public record ConceptDetails(
        String name,
        int sourceCount,
        List<Relation> outgoing,
        int outgoingCount,
        List<Relation> incoming,
        int incomingCount
) {

    static final int MAX_RELATIONS = 50;

    /**
     * @param concept  concept at the other end of the relation
     * @param citation chunk that supports the relation
     */
    public record Relation(String predicate, String concept, int sourceCount, ConceptCitation citation) {
    }

    /**
     * @param name      name of the concept; case is ignored
     * @param citations every relation that has the concept as subject or object
     */
    public static ConceptDetails from(String name, List<ConceptCitation> citations) {
        List<Relation> outgoing = relations(
                citations.stream().filter(citation -> citation.subject().equalsIgnoreCase(name)).toList(),
                ConceptCitation::object
        );
        List<Relation> incoming = relations(
                citations.stream().filter(citation -> !citation.subject().equalsIgnoreCase(name)).toList(),
                ConceptCitation::subject
        );
        int sourceCount = (int) citations.stream().map(ConceptCitation::sourceId).distinct().count();

        String writtenName = citations.stream()
                .flatMap(citation -> Stream.of(citation.subject(), citation.object()))
                .filter(name::equalsIgnoreCase)
                .findFirst()
                .orElse(name);

        return new ConceptDetails(
                writtenName,
                sourceCount,
                outgoing.stream().limit(MAX_RELATIONS).toList(),
                outgoing.size(),
                incoming.stream().limit(MAX_RELATIONS).toList(),
                incoming.size()
        );
    }

    private static List<Relation> relations(List<ConceptCitation> citations,
                                            Function<ConceptCitation, String> otherConcept) {
        record Key(String predicate, String concept) {
        }
        Map<Key, List<ConceptCitation>> grouped = citations.stream().collect(Collectors.groupingBy(
                citation -> new Key(citation.predicate(), otherConcept.apply(citation)),
                LinkedHashMap::new,
                Collectors.toList()
        ));

        return grouped.entrySet().stream()
                .map(entry -> new Relation(
                        entry.getKey().predicate(),
                        entry.getKey().concept(),
                        (int) entry.getValue().stream().map(ConceptCitation::sourceId).distinct().count(),
                        entry.getValue().getFirst()
                ))
                .sorted(Comparator.comparingInt(Relation::sourceCount).reversed()
                        .thenComparing(Relation::concept)
                        .thenComparing(Relation::predicate))
                .toList();
    }
}
