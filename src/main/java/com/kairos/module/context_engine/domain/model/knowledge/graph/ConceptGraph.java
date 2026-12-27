package com.kairos.module.context_engine.domain.model.knowledge.graph;

import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Concepts of a user and the relations between them.
 *
 * @param totalConcepts number of concepts that match the filter, including those left out by the limit
 */
public record ConceptGraph(List<Node> nodes, List<Edge> edges, int totalConcepts) {

    /**
     * @param degree      number of different concepts connected to this one
     * @param sourceCount number of sources that cite the concept
     */
    public record Node(String concept, int degree, int sourceCount) {
    }

    public record Edge(String subject, String predicate, String object, int sourceCount) {
    }

    public boolean truncated() {
        return nodes.size() < totalConcepts;
    }

    /** When the limit is reached, keeps the concepts closest to the center and then the most connected ones. */
    public static ConceptGraph from(List<ConceptLink> links, GraphFilter filter) {
        List<ConceptLink> visible = links.stream()
                .filter(link -> !link.subject().equals(link.object()))
                .filter(link -> filter.sourceId() == null || filter.sourceId().equals(link.sourceId()))
                .toList();

        Map<String, Set<String>> neighbors = new HashMap<>();
        Map<String, Set<UUID>> sources = new HashMap<>();
        for (ConceptLink link : visible) {
            connect(link.subject(), link.object(), link.sourceId(), neighbors, sources);
            connect(link.object(), link.subject(), link.sourceId(), neighbors, sources);
        }

        Map<String, Integer> distances = distances(neighbors, filter);
        List<Node> matching = distances.keySet().stream()
                .map(concept -> new Node(concept, neighbors.get(concept).size(), sources.get(concept).size()))
                .sorted(Comparator.comparingInt((Node node) -> distances.get(node.concept()))
                        .thenComparing(Comparator.comparingInt(Node::degree).reversed())
                        .thenComparing(Node::concept))
                .toList();
        List<Node> nodes = matching.stream().limit(filter.limit()).toList();

        return new ConceptGraph(nodes, edgesBetween(nodes, visible), matching.size());
    }

    private static void connect(String concept, String neighbor, UUID sourceId,
                                Map<String, Set<String>> neighbors, Map<String, Set<UUID>> sources) {
        neighbors.computeIfAbsent(concept, ignored -> new HashSet<>()).add(neighbor);
        sources.computeIfAbsent(concept, ignored -> new HashSet<>()).add(sourceId);
    }

    /**
     * Distance of each matching concept from the center, or zero for all of them when there is no center.
     * Concepts below the minimum degree are not crossed, so everything that is reached stays connected.
     */
    private static Map<String, Integer> distances(Map<String, Set<String>> neighbors, GraphFilter filter) {
        Map<String, Integer> distances = new HashMap<>();
        if (filter.concept() == null) {
            neighbors.forEach((concept, connected) -> {
                if (connected.size() >= filter.minDegree()) {
                    distances.put(concept, 0);
                }
            });
            return distances;
        }
        Deque<String> queue = new ArrayDeque<>();
        neighbors.keySet().stream().filter(filter.concept()::equalsIgnoreCase).findFirst().ifPresent(center -> {
            distances.put(center, 0);
            queue.add(center);
        });
        while (!queue.isEmpty()) {
            String concept = queue.remove();
            int next = distances.get(concept) + 1;
            if (next > filter.depth()) {
                break;
            }
            for (String neighbor : neighbors.get(concept)) {
                if (neighbors.get(neighbor).size() >= filter.minDegree() && distances.putIfAbsent(neighbor, next) == null) {
                    queue.add(neighbor);
                }
            }
        }
        return distances;
    }

    private static List<Edge> edgesBetween(List<Node> nodes, List<ConceptLink> links) {
        Set<String> concepts = nodes.stream().map(Node::concept).collect(Collectors.toSet());

        record Relation(String subject, String predicate, String object) {
        }
        Map<Relation, Set<UUID>> sources = new LinkedHashMap<>();
        for (ConceptLink link : links) {
            if (concepts.contains(link.subject()) && concepts.contains(link.object())) {
                sources.computeIfAbsent(new Relation(link.subject(), link.predicate(), link.object()),
                        ignored -> new HashSet<>()).add(link.sourceId());
            }
        }
        return sources.entrySet().stream()
                .map(entry -> new Edge(entry.getKey().subject(), entry.getKey().predicate(),
                        entry.getKey().object(), entry.getValue().size()))
                .toList();
    }
}
