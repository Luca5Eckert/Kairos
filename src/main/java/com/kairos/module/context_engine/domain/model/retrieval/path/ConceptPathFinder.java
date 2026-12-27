package com.kairos.module.context_engine.domain.model.retrieval.path;

import com.kairos.module.context_engine.domain.model.knowledge.KnowledgeTriple;
import com.kairos.module.context_engine.domain.model.retrieval.seed.ConceptSeedTarget;
import com.kairos.module.context_engine.domain.model.retrieval.seed.GraphSeed;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Finds the path that links the concepts of a question through the triples activated by its answer.
 */
public final class ConceptPathFinder {

    static final int MAX_STEPS = 5;

    private ConceptPathFinder() {
    }

    /**
     * Prefers the pair of concept seeds with the highest total weight and, on a tie, the shortest path.
     * Relations are followed in both directions.
     *
     * @return the steps in order, or an empty list when no two seeds are connected
     */
    public static List<PathStep> find(List<GraphSeed> seeds, List<KnowledgeTriple> triples) {
        Map<String, List<PathStep>> stepsByConcept = stepsByConcept(triples);
        List<WeightedConcept> concepts = connectedSeeds(seeds, stepsByConcept);

        List<PathStep> best = List.of();
        double bestWeight = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < concepts.size(); i++) {
            for (int j = i + 1; j < concepts.size(); j++) {
                double weight = concepts.get(i).weight() + concepts.get(j).weight();
                if (weight < bestWeight) {
                    break;
                }
                List<PathStep> path = shortestPath(concepts.get(i).key(), concepts.get(j).key(), stepsByConcept);
                if (!path.isEmpty() && (weight > bestWeight || path.size() < best.size())) {
                    best = path;
                    bestWeight = weight;
                }
            }
        }
        return best;
    }

    private static Map<String, List<PathStep>> stepsByConcept(List<KnowledgeTriple> triples) {
        Map<String, List<PathStep>> steps = new HashMap<>();
        for (KnowledgeTriple triple : triples) {
            String subject = triple.subject().name();
            String object = triple.object().name();
            UUID chunkId = triple.passage() == null ? null : triple.passage().chunkId();
            steps.computeIfAbsent(key(subject), ignored -> new ArrayList<>())
                    .add(new PathStep(subject, triple.predicate(), object, false, chunkId));
            steps.computeIfAbsent(key(object), ignored -> new ArrayList<>())
                    .add(new PathStep(object, triple.predicate(), subject, true, chunkId));
        }
        return steps;
    }

    private static List<WeightedConcept> connectedSeeds(List<GraphSeed> seeds, Map<String, List<PathStep>> steps) {
        Map<String, Double> weights = new HashMap<>();
        for (GraphSeed seed : seeds) {
            if (seed.target() instanceof ConceptSeedTarget target && steps.containsKey(key(target.concept().name()))) {
                weights.merge(key(target.concept().name()), seed.weight(), Math::max);
            }
        }
        return weights.entrySet().stream()
                .map(entry -> new WeightedConcept(entry.getKey(), entry.getValue()))
                .sorted(Comparator.comparingDouble(WeightedConcept::weight).reversed()
                        .thenComparing(WeightedConcept::key))
                .toList();
    }

    private static List<PathStep> shortestPath(String start, String end, Map<String, List<PathStep>> steps) {
        Map<String, List<PathStep>> pathTo = new HashMap<>();
        pathTo.put(start, List.of());
        Deque<String> queue = new ArrayDeque<>(List.of(start));

        while (!queue.isEmpty()) {
            String concept = queue.remove();
            List<PathStep> path = pathTo.get(concept);
            if (concept.equals(end)) {
                return path;
            }
            if (path.size() == MAX_STEPS) {
                continue;
            }
            for (PathStep step : steps.getOrDefault(concept, List.of())) {
                String next = key(step.to());
                if (!pathTo.containsKey(next)) {
                    List<PathStep> extended = new ArrayList<>(path);
                    extended.add(step);
                    pathTo.put(next, List.copyOf(extended));
                    queue.add(next);
                }
            }
        }
        return List.of();
    }

    private static String key(String concept) {
        return concept.strip().toLowerCase(Locale.ROOT);
    }

    private record WeightedConcept(String key, double weight) {
    }
}
