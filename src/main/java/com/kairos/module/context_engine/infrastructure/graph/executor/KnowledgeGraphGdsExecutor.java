package com.kairos.module.context_engine.infrastructure.graph.executor;

import com.kairos.module.context_engine.infrastructure.graph.repository.projection.GraphExpansionResult;
import com.kairos.module.context_engine.infrastructure.graph.repository.projection.PassageScoringResult;
import com.kairos.module.context_engine.domain.model.knowledge.Concept;
import org.neo4j.driver.Driver;
import org.springframework.stereotype.Component;
import org.neo4j.driver.TransactionConfig;
import org.springframework.beans.factory.annotation.Value;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Component
public class KnowledgeGraphGdsExecutor {

    private static final String PROJECT_KNOWLEDGE_GRAPH = """
            CALL gds.graph.project.cypher(
                $graphName,
                '
                MATCH (p:Passage)
                WHERE p.user_id = $userId
                RETURN id(p) AS id
                UNION
                MATCH (:Passage {user_id: $userId})-[r:CONTAINS]->(n:PhraseNode)
                WHERE r.user_id = $userId
                RETURN id(n) AS id
                UNION
                MATCH (s:PhraseNode)-[r:TRIPLE]->(o:PhraseNode)
                WHERE r.user_id = $userId
                RETURN id(s) AS id
                UNION
                MATCH (s:PhraseNode)-[r:TRIPLE]->(o:PhraseNode)
                WHERE r.user_id = $userId
                RETURN id(o) AS id
                ',
                '
                MATCH (p:Passage {user_id: $userId})-[r:CONTAINS]->(n:PhraseNode)
                WHERE r.user_id = $userId
                RETURN id(p) AS source, id(n) AS target, coalesce(r.weight, 1.0) AS weight
                UNION ALL
                MATCH (s:PhraseNode)-[r:TRIPLE]->(o:PhraseNode)
                WHERE r.user_id = $userId
                RETURN id(s) AS source, id(o) AS target, coalesce(r.weight, 1.0) AS weight
                ',
                {
                    parameters: {userId: $userId},
                    validateRelationships: false
                }
            )
            YIELD graphName AS name
            RETURN name
            """;

    /**
     * PPR → activated PhraseNodes → join to Passage → group by passage → max(score).
     * Grouping, ordering and limiting happen inside Cypher — the caller receives
     * a ready-to-map list with no further aggregation needed.
     *
     * No triple join here: keeping the two concerns in separate queries eliminates
     * the (passages × triples) cartesian product that the combined query produced.
     */
    private static final String RUN_PPR_PASSAGE_SCORES = """
            WITH $passageSeeds AS passageSeeds, $conceptSeeds AS conceptSeeds
            CALL {
                WITH passageSeeds
                UNWIND passageSeeds AS seed
                MATCH (node:Passage {chunkId: seed.chunkId, user_id: $userId})
                RETURN collect({nodeId: id(node), weight: seed.weight}) AS passageSourceNodes
            }
            CALL {
                WITH conceptSeeds
                UNWIND conceptSeeds AS seed
                MATCH (node:PhraseNode {name: seed.name})
                WHERE EXISTS {
                    MATCH (:Passage {user_id: $userId})-[contains:CONTAINS]->(node)
                    WHERE contains.user_id = $userId
                }
                   OR EXISTS {
                    MATCH (node)-[triple:TRIPLE]-(:PhraseNode)
                    WHERE triple.user_id = $userId
                }
                RETURN collect({nodeId: id(node), weight: seed.weight}) AS conceptSourceNodes
            }
            WITH passageSourceNodes + conceptSourceNodes AS sourceSeeds
            WHERE size(sourceSeeds) > 0
            UNWIND sourceSeeds AS sourceSeed

            CALL gds.pageRank.stream($graphName, {
                maxIterations: $maxIterations,
                dampingFactor: $dampingFactor,
                sourceNodes: [sourceSeed.nodeId],
                relationshipWeightProperty: 'weight'
            })
            YIELD nodeId, score
            WITH nodeId, sum(score * sourceSeed.weight) AS score

            WITH gds.util.asNode(nodeId) AS phrase, score
            WHERE score >= $scoreThreshold AND phrase:PhraseNode

            MATCH (passage:Passage {user_id: $userId})-[contains:CONTAINS]->(phrase)
            WHERE contains.user_id = $userId
            WITH passage.chunkId AS chunkId, max(score) AS score
            ORDER BY score DESC
            LIMIT $limit

            RETURN chunkId, score
            """;

    /**
     * PPR → activated PhraseNodes → outgoing TRIPLE relationships.
     * The chunk the triple belongs to is read from the relationship property (r.chunk_id),
     * so no Passage join is required — zero cartesian risk.
     *
     * No LIMIT: the full activated-triple set must be preserved regardless of
     * how many passages were selected in the scoring query.
     */
    private static final String RUN_PPR_ACTIVATED_TRIPLES = """
            WITH $passageSeeds AS passageSeeds, $conceptSeeds AS conceptSeeds
            CALL {
                WITH passageSeeds
                UNWIND passageSeeds AS seed
                MATCH (node:Passage {chunkId: seed.chunkId, user_id: $userId})
                RETURN collect({nodeId: id(node), weight: seed.weight}) AS passageSourceNodes
            }
            CALL {
                WITH conceptSeeds
                UNWIND conceptSeeds AS seed
                MATCH (node:PhraseNode {name: seed.name})
                WHERE EXISTS {
                    MATCH (:Passage {user_id: $userId})-[contains:CONTAINS]->(node)
                    WHERE contains.user_id = $userId
                }
                   OR EXISTS {
                    MATCH (node)-[triple:TRIPLE]-(:PhraseNode)
                    WHERE triple.user_id = $userId
                }
                RETURN collect({nodeId: id(node), weight: seed.weight}) AS conceptSourceNodes
            }
            WITH passageSourceNodes + conceptSourceNodes AS sourceSeeds
            WHERE size(sourceSeeds) > 0
            UNWIND sourceSeeds AS sourceSeed

            CALL gds.pageRank.stream($graphName, {
                maxIterations: $maxIterations,
                dampingFactor: $dampingFactor,
                sourceNodes: [sourceSeed.nodeId],
                relationshipWeightProperty: 'weight'
            })
            YIELD nodeId, score
            WITH nodeId, sum(score * sourceSeed.weight) AS score

            WITH gds.util.asNode(nodeId) AS phrase, score
            WHERE score >= $scoreThreshold AND phrase:PhraseNode

            MATCH (phrase)-[r:TRIPLE]->(target:PhraseNode)
            WHERE r.user_id = $userId

            RETURN
                coalesce(r.subject_name, phrase.name) AS subject,
                r.predicate                           AS predicate,
                coalesce(r.object_name, target.name)  AS object,
                r.chunk_id                            AS chunkId,
                score                                 AS score,
                coalesce(r.weight, 1.0)               AS weight
            ORDER BY score DESC
            """;

    private static final String DROP_PROJECTED_GRAPH = """
            CALL gds.graph.drop($graphName, false)
            YIELD graphName AS dropped
            RETURN dropped
            """;

    private static final String DROP_ORPHAN_PROJECTIONS = """
            CALL gds.graph.list()
            YIELD graphName, creationTime
            WHERE graphName STARTS WITH 'hipporag-'
              AND creationTime < datetime() - duration({milliseconds: $minAgeMs})
            CALL gds.graph.drop(graphName, false) YIELD graphName AS dropped
            RETURN dropped
            """;

    private final Driver neo4jDriver;
    private final TransactionConfig searchConfig;

    /** @param searchTimeout longest time for each query, so Neo4j also stops the work of a search that gave up */
    public KnowledgeGraphGdsExecutor(
            Driver neo4jDriver,
            @Value("${kairos.graph.search-timeout:10s}") Duration searchTimeout
    ) {
        this.neo4jDriver = neo4jDriver;
        this.searchConfig = TransactionConfig.builder().withTimeout(searchTimeout).build();
    }

    public void projectKnowledgeGraph(String graphName, UUID userId) {
        runWrite(PROJECT_KNOWLEDGE_GRAPH, Map.of(
                "graphName", graphName,
                "userId", userId.toString()
        ));
    }

    public List<PassageScoringResult> runPPRPassageScores(
            String graphName,
            List<WeightedPassageSeed> passageSeeds,
            List<WeightedConceptSeed> conceptSeeds,
            int maxIterations,
            double dampingFactor,
            double scoreThreshold,
            int limit,
            UUID userId
    ) {
        try (var session = neo4jDriver.session()) {
            return session.executeRead(transaction ->
                    transaction.run(RUN_PPR_PASSAGE_SCORES, Map.of(
                            "graphName",      graphName,
                            "userId",         userId.toString(),
                            "passageSeeds",   toPassageSeedParams(passageSeeds),
                            "conceptSeeds",   toConceptSeedParams(conceptSeeds),
                            "maxIterations",  (long) maxIterations,
                            "dampingFactor",  dampingFactor,
                            "scoreThreshold", scoreThreshold,
                            "limit",          (long) limit
                    )).list(record -> new PassageScoringResult(
                            nullableString(record.get("chunkId")),
                            record.get("score").isNull() ? 0d : record.get("score").asDouble()
                    )),
                    searchConfig
            );
        }
    }

    public List<GraphExpansionResult> runPPRActivatedTriples(
            String graphName,
            List<WeightedPassageSeed> passageSeeds,
            List<WeightedConceptSeed> conceptSeeds,
            int maxIterations,
            double dampingFactor,
            double scoreThreshold,
            UUID userId
    ) {
        try (var session = neo4jDriver.session()) {
            return session.executeRead(transaction ->
                    transaction.run(RUN_PPR_ACTIVATED_TRIPLES, Map.of(
                            "graphName",      graphName,
                            "userId",         userId.toString(),
                            "passageSeeds",   toPassageSeedParams(passageSeeds),
                            "conceptSeeds",   toConceptSeedParams(conceptSeeds),
                            "maxIterations",  (long) maxIterations,
                            "dampingFactor",  dampingFactor,
                            "scoreThreshold", scoreThreshold
                    )).list(record -> new DriverGraphExpansionResult(
                            nullableString(record.get("subject")),
                            nullableString(record.get("predicate")),
                            nullableString(record.get("object")),
                            nullableString(record.get("chunkId")),
                            record.get("score").isNull()  ? 0d : record.get("score").asDouble(),
                            record.get("weight").isNull() ? 1d : record.get("weight").asDouble()
                    )),
                    searchConfig
            );
        }
    }

    public void dropProjectedGraph(String graphName) {
        runWrite(DROP_PROJECTED_GRAPH, Map.of("graphName", graphName));
    }

    /**
     * Drops projections older than {@code minAge}. Younger ones may belong to a search still running.
     */
    public List<String> dropOrphanProjections(Duration minAge) {
        try (var session = neo4jDriver.session()) {
            return session.executeWrite(transaction ->
                    transaction.run(DROP_ORPHAN_PROJECTIONS, Map.of("minAgeMs", minAge.toMillis()))
                            .list(record -> record.get("dropped").asString())
            );
        }
    }

    private void runWrite(String query, Map<String, Object> parameters) {
        try (var session = neo4jDriver.session()) {
            session.executeWrite(transaction -> {
                transaction.run(query, parameters).consume();
                return null;
            }, searchConfig);
        }
    }

    private String nullableString(org.neo4j.driver.Value value) {
        return value == null || value.isNull() ? null : value.asString();
    }

    private List<Map<String, Object>> toPassageSeedParams(List<WeightedPassageSeed> seeds) {
        return seeds.stream()
                .map(seed -> Map.<String, Object>of(
                        "chunkId", seed.chunkId(),
                        "weight", seed.weight()
                ))
                .toList();
    }

    private List<Map<String, Object>> toConceptSeedParams(List<WeightedConceptSeed> seeds) {
        return seeds.stream()
                .map(seed -> Map.<String, Object>of(
                        "name", Concept.create(seed.name()).key(),
                        "weight", seed.weight()
                ))
                .toList();
    }

    private record DriverGraphExpansionResult(
            String subject,
            String predicate,
            String object,
            String chunkId,
            double score,
            double weight
    ) implements GraphExpansionResult {}

    public record WeightedPassageSeed(String chunkId, double weight) {}

    public record WeightedConceptSeed(String name, double weight) {}
}
