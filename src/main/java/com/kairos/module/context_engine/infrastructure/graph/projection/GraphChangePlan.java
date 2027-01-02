package com.kairos.module.context_engine.infrastructure.graph.projection;

import com.kairos.module.context_engine.domain.model.knowledge.Concept;
import com.kairos.module.context_engine.domain.model.projection.ChunkProjection;
import com.kairos.module.context_engine.domain.model.projection.ElementChanges;
import com.kairos.module.context_engine.domain.model.projection.ProjectedTriple;
import com.kairos.module.context_engine.domain.model.projection.ProjectionChanges;
import com.kairos.module.context_engine.infrastructure.graph.projection.GraphState.ContainsState;
import com.kairos.module.context_engine.infrastructure.graph.projection.GraphState.PassageState;
import com.kairos.module.context_engine.infrastructure.graph.projection.GraphState.TripleState;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * The writes that make the graph match the expected projections. Anything in {@link GraphState} that no projection
 * expects is removed, so a plan without projections removes it all.
 */
final class GraphChangePlan {

    static final double DEFAULT_WEIGHT = 1.0;

    final List<String> relationshipsToRemove = new ArrayList<>();
    final List<String> passagesToRemove = new ArrayList<>();
    final List<Map<String, Object>> passagesToCreate = new ArrayList<>();
    final List<Map<String, Object>> passagesToUpdate = new ArrayList<>();
    final List<Map<String, Object>> containsToCreate = new ArrayList<>();
    final List<Map<String, Object>> containsToUpdate = new ArrayList<>();
    final List<Map<String, Object>> triplesToCreate = new ArrayList<>();
    final List<Map<String, Object>> triplesToUpdate = new ArrayList<>();
    /** Names of the concepts that the new relationships connect. */
    final Set<String> conceptsToEnsure = new LinkedHashSet<>();

    private long removedContains;
    private long removedTriples;
    private long unknownWeights;

    private GraphChangePlan() {
    }

    static GraphChangePlan create(Collection<ChunkProjection> projections, GraphState state) {
        GraphChangePlan plan = new GraphChangePlan();
        Map<String, ChunkProjection> expected = new LinkedHashMap<>();
        projections.forEach(projection -> expected.put(projection.chunkId().toString(), projection));

        Map<String, String> keptPassages = plan.comparePassages(expected, state.passages());
        plan.compareContains(expected, state.contains(), keptPassages);
        plan.compareTriples(expected, state.triples());
        return plan;
    }

    ProjectionChanges changes() {
        return new ProjectionChanges(
                new ElementChanges(passagesToCreate.size(), passagesToUpdate.size(), passagesToRemove.size()),
                new ElementChanges(containsToCreate.size(), containsToUpdate.size(), removedContains),
                new ElementChanges(triplesToCreate.size(), triplesToUpdate.size(), removedTriples),
                unknownWeights
        );
    }

    /** @return the node kept for each chunk that already has one */
    private Map<String, String> comparePassages(Map<String, ChunkProjection> expected, List<PassageState> passages) {
        Map<String, String> kept = new HashMap<>();
        for (PassageState passage : passages) {
            ChunkProjection projection = expected.get(passage.chunkId());
            if (projection == null || kept.putIfAbsent(passage.chunkId(), passage.elementId()) != null) {
                passagesToRemove.add(passage.elementId());
                continue;
            }
            String userId = projection.userId().toString();
            if (!userId.equals(passage.userId())) {
                passagesToUpdate.add(Map.of("elementId", passage.elementId(), "userId", userId));
            }
        }
        expected.forEach((chunkId, projection) -> {
            if (!kept.containsKey(chunkId)) {
                passagesToCreate.add(Map.of("chunkId", chunkId, "userId", projection.userId().toString()));
            }
        });
        return kept;
    }

    private void compareContains(Map<String, ChunkProjection> expected, List<ContainsState> contains,
                                 Map<String, String> keptPassages) {
        record Key(String chunkId, String concept, String userId) {
        }
        Set<Key> missing = new LinkedHashSet<>();
        expected.forEach((chunkId, projection) -> projection.triples().forEach(triple -> {
            missing.add(new Key(chunkId, triple.subject().key(), projection.userId().toString()));
            missing.add(new Key(chunkId, triple.object().key(), projection.userId().toString()));
        }));

        for (ContainsState current : contains) {
            boolean keptPassage = current.passageElementId().equals(keptPassages.get(current.chunkId()));
            if (!keptPassage || !missing.remove(new Key(current.chunkId(), current.concept(), current.userId()))) {
                relationshipsToRemove.add(current.elementId());
                removedContains++;
            } else if (!Objects.equals(current.weight(), DEFAULT_WEIGHT)) {
                containsToUpdate.add(Map.of("elementId", current.elementId(), "weight", DEFAULT_WEIGHT));
            }
        }
        missing.forEach(key -> {
            conceptsToEnsure.add(key.concept());
            containsToCreate.add(Map.of("chunkId", key.chunkId(), "concept", key.concept(), "userId", key.userId()));
        });
    }

    private void compareTriples(Map<String, ChunkProjection> expected, List<TripleState> triples) {
        Map<TripleKey, List<ProjectedTriple>> missing = spellingsByKey(expected);
        Map<TripleKey, Double> removedWeights = new HashMap<>();

        for (TripleState current : triples) {
            List<ProjectedTriple> spellings = missing.remove(TripleKey.of(current));
            if (spellings == null) {
                relationshipsToRemove.add(current.elementId());
                removedTriples++;
                if (current.weight() != null) {
                    removedWeights.put(withoutOwnerAndCase(current), current.weight());
                }
            } else if (spellings.stream().noneMatch(spelling -> matches(spelling, current))) {
                updateTriple(current, spellings.getFirst());
            }
        }
        missing.forEach((key, spellings) ->
                createTriple(key, spellings.getFirst(), removedWeights.get(key.withoutOwner())));
    }

    private static Map<TripleKey, List<ProjectedTriple>> spellingsByKey(Map<String, ChunkProjection> expected) {
        Map<TripleKey, List<ProjectedTriple>> spellings = new LinkedHashMap<>();
        expected.forEach((chunkId, projection) -> projection.triples().forEach(triple -> {
            TripleKey key = new TripleKey(chunkId, triple.subject().key(), triple.predicate(), triple.object().key(),
                    projection.userId().toString());
            spellings.computeIfAbsent(key, ignored -> new ArrayList<>()).add(triple);
        }));
        return spellings;
    }

    private void updateTriple(TripleState current, ProjectedTriple triple) {
        triplesToUpdate.add(Map.of(
                "elementId", current.elementId(),
                "subjectName", triple.subject().name(),
                "objectName", triple.object().name(),
                "weight", firstKnown(triple.weight(), current.weight())
        ));
    }

    private void createTriple(TripleKey key, ProjectedTriple triple, Double removedWeight) {
        if (triple.weight() == null && removedWeight == null) {
            unknownWeights++;
        }
        conceptsToEnsure.add(key.subject());
        conceptsToEnsure.add(key.object());
        triplesToCreate.add(Map.of(
                "chunkId", key.chunkId(),
                "subject", key.subject(),
                "predicate", key.predicate(),
                "object", key.object(),
                "userId", key.userId(),
                "subjectName", triple.subject().name(),
                "objectName", triple.object().name(),
                "weight", firstKnown(triple.weight(), removedWeight)
        ));
    }

    /**
     * Spellings that differ only in case share one relationship, which keeps the last one written. PostgreSQL does
     * not know which one was the last, so any of them is right.
     */
    private static boolean matches(ProjectedTriple expected, TripleState current) {
        return expected.subject().name().equals(current.subjectName())
                && expected.object().name().equals(current.objectName())
                && current.weight() != null
                && (expected.weight() == null || expected.weight().equals(current.weight()));
    }

    private static double firstKnown(Double weight, Double fallback) {
        if (weight != null) {
            return weight;
        }
        return fallback != null ? fallback : DEFAULT_WEIGHT;
    }

    /** Lets a relationship replaced because of its owner or of an old spelling of the nodes keep its weight. */
    private static TripleKey withoutOwnerAndCase(TripleState triple) {
        return new TripleKey(triple.chunkId(), normalize(triple.subject()), triple.predicate(),
                normalize(triple.object()), null);
    }

    private static String normalize(String concept) {
        return concept == null || concept.isBlank() ? concept : Concept.create(concept).key();
    }

    private record TripleKey(String chunkId, String subject, String predicate, String object, String userId) {

        private static TripleKey of(TripleState triple) {
            return new TripleKey(triple.chunkId(), triple.subject(), triple.predicate(), triple.object(),
                    triple.userId());
        }

        private TripleKey withoutOwner() {
            return new TripleKey(chunkId, subject, predicate, object, null);
        }
    }
}
