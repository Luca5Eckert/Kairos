package com.kairos.module.context_engine.infrastructure.graph.projection;

import com.kairos.module.context_engine.domain.model.projection.ChunkProjection;
import com.kairos.module.context_engine.domain.model.projection.ProjectionChanges;
import com.kairos.module.context_engine.domain.port.graph.GraphProjectionStore;
import com.kairos.module.context_engine.infrastructure.graph.projection.GraphState.ContainsState;
import com.kairos.module.context_engine.infrastructure.graph.projection.GraphState.PassageState;
import com.kairos.module.context_engine.infrastructure.graph.projection.GraphState.TripleState;
import org.neo4j.driver.Driver;
import org.neo4j.driver.TransactionContext;
import org.neo4j.driver.Value;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Reads the graph, compares it in memory, and writes only the differences, in one transaction for each batch.
 */
public class Neo4jGraphProjectionStore implements GraphProjectionStore {

    private static final List<String> CREATE_INDEXES = List.of(
            "CREATE INDEX passage_chunk_id IF NOT EXISTS FOR (p:Passage) ON (p.chunkId)",
            "CREATE INDEX phrase_node_name IF NOT EXISTS FOR (n:PhraseNode) ON (n.name)",
            "CREATE INDEX triple_chunk_id IF NOT EXISTS FOR ()-[r:TRIPLE]-() ON (r.chunk_id)",
            "CALL db.awaitIndexes(300)"
    );

    private static final String READ_PASSAGES = """
            UNWIND $chunkIds AS chunkId
            MATCH (p:Passage {chunkId: chunkId})
            RETURN elementId(p) AS elementId, chunkId, p.user_id AS userId
            ORDER BY elementId
            """;

    private static final String READ_CONTAINS = """
            UNWIND $chunkIds AS chunkId
            MATCH (p:Passage {chunkId: chunkId})-[r:CONTAINS]->(n:PhraseNode)
            RETURN elementId(r) AS elementId, elementId(p) AS passageElementId, chunkId, n.name AS concept,
                   r.user_id AS userId, r.weight AS weight
            ORDER BY elementId
            """;

    private static final String READ_TRIPLES = """
            UNWIND $chunkIds AS chunkId
            MATCH (s:PhraseNode)-[r:TRIPLE]->(o:PhraseNode)
            WHERE r.chunk_id = chunkId
            RETURN elementId(r) AS elementId, chunkId, s.name AS subject, r.predicate AS predicate, o.name AS object,
                   r.user_id AS userId, r.subject_name AS subjectName, r.object_name AS objectName,
                   r.weight AS weight
            ORDER BY elementId
            """;

    private static final String REMOVE_RELATIONSHIPS = """
            MATCH ()-[r]->()
            WHERE elementId(r) IN $rows
            DELETE r
            """;

    private static final String REMOVE_PASSAGES = """
            MATCH (p:Passage)
            WHERE elementId(p) IN $rows
            DETACH DELETE p
            """;

    private static final String UPDATE_PASSAGES = """
            UNWIND $rows AS row
            MATCH (p:Passage)
            WHERE elementId(p) = row.elementId
            SET p.user_id = row.userId
            """;

    private static final String CREATE_PASSAGES = """
            UNWIND $rows AS row
            MERGE (p:Passage {chunkId: row.chunkId})
            SET p.user_id = row.userId
            """;

    private static final String CREATE_CONCEPTS = """
            UNWIND $rows AS name
            MERGE (:PhraseNode {name: name})
            """;

    private static final String UPDATE_CONTAINS = """
            UNWIND $rows AS row
            MATCH ()-[r:CONTAINS]->()
            WHERE elementId(r) = row.elementId
            SET r.weight = row.weight
            """;

    /*
     * No constraint makes the name of a concept unique, so each query below picks a single node. Otherwise a
     * repeated node would also repeat the relationship.
     */
    private static final String CREATE_CONTAINS = """
            UNWIND $rows AS row
            MATCH (p:Passage {chunkId: row.chunkId})
            CALL {
                WITH row
                MATCH (node:PhraseNode {name: row.concept})
                RETURN node AS n ORDER BY elementId(node) LIMIT 1
            }
            MERGE (p)-[r:CONTAINS {user_id: row.userId}]->(n)
            SET r.weight = 1.0
            """;

    private static final String UPDATE_TRIPLES = """
            UNWIND $rows AS row
            MATCH ()-[r:TRIPLE]->()
            WHERE elementId(r) = row.elementId
            SET r.weight = row.weight, r.subject_name = row.subjectName, r.object_name = row.objectName
            """;

    private static final String CREATE_TRIPLES = """
            UNWIND $rows AS row
            CALL {
                WITH row
                MATCH (node:PhraseNode {name: row.subject})
                RETURN node AS s ORDER BY elementId(node) LIMIT 1
            }
            CALL {
                WITH row
                MATCH (node:PhraseNode {name: row.object})
                RETURN node AS o ORDER BY elementId(node) LIMIT 1
            }
            MERGE (s)-[r:TRIPLE {predicate: row.predicate, chunk_id: row.chunkId, user_id: row.userId}]->(o)
            SET r.weight = row.weight, r.subject_name = row.subjectName, r.object_name = row.objectName
            """;

    /** Also looks at the triples because one can be left without its passage. */
    private static final String FIND_CHUNK_IDS = """
            CALL {
                MATCH (p:Passage)
                WHERE p.chunkId > $after AND ($userId IS NULL OR p.user_id = $userId)
                RETURN DISTINCT p.chunkId AS chunkId ORDER BY chunkId LIMIT $limit
                UNION
                MATCH (:PhraseNode)-[r:TRIPLE]->(:PhraseNode)
                WHERE r.chunk_id > $after AND ($userId IS NULL OR r.user_id = $userId)
                RETURN DISTINCT r.chunk_id AS chunkId ORDER BY chunkId LIMIT $limit
            }
            RETURN chunkId ORDER BY chunkId LIMIT $limit
            """;

    private final Driver neo4jDriver;

    public Neo4jGraphProjectionStore(Driver neo4jDriver) {
        this.neo4jDriver = neo4jDriver;
    }

    @Override
    public void prepare() {
        try (var session = neo4jDriver.session()) {
            CREATE_INDEXES.forEach(statement -> session.run(statement).consume());
        }
    }

    @Override
    public ProjectionChanges reconcile(List<ChunkProjection> projections, boolean dryRun) {
        List<String> chunkIds = projections.stream().map(projection -> projection.chunkId().toString()).toList();
        return apply(chunkIds, projections, dryRun);
    }

    @Override
    public ProjectionChanges removeChunks(List<String> chunkIds, boolean dryRun) {
        return apply(chunkIds, List.of(), dryRun);
    }

    @Override
    public List<String> findChunkIds(UUID userId, String after, int limit) {
        Map<String, Object> parameters = new HashMap<>();
        parameters.put("userId", userId == null ? null : userId.toString());
        parameters.put("after", after);
        parameters.put("limit", (long) limit);
        try (var session = neo4jDriver.session()) {
            return session.executeRead(transaction ->
                    transaction.run(FIND_CHUNK_IDS, parameters).list(row -> row.get("chunkId").asString()));
        }
    }

    private ProjectionChanges apply(List<String> chunkIds, List<ChunkProjection> projections, boolean dryRun) {
        try (var session = neo4jDriver.session()) {
            if (dryRun) {
                return session.executeRead(transaction ->
                        GraphChangePlan.create(projections, read(transaction, chunkIds)).changes());
            }
            return session.executeWrite(transaction -> {
                GraphChangePlan plan = GraphChangePlan.create(projections, read(transaction, chunkIds));
                write(transaction, plan);
                return plan.changes();
            });
        }
    }

    private static GraphState read(TransactionContext transaction, List<String> chunkIds) {
        Map<String, Object> parameters = Map.of("chunkIds", chunkIds);
        return new GraphState(
                transaction.run(READ_PASSAGES, parameters).list(row -> new PassageState(
                        text(row.get("elementId")), text(row.get("chunkId")), text(row.get("userId")))),
                transaction.run(READ_CONTAINS, parameters).list(row -> new ContainsState(
                        text(row.get("elementId")), text(row.get("passageElementId")), text(row.get("chunkId")),
                        text(row.get("concept")), text(row.get("userId")), number(row.get("weight")))),
                transaction.run(READ_TRIPLES, parameters).list(row -> new TripleState(
                        text(row.get("elementId")), text(row.get("chunkId")), text(row.get("subject")),
                        text(row.get("predicate")), text(row.get("object")), text(row.get("userId")),
                        text(row.get("subjectName")), text(row.get("objectName")), number(row.get("weight"))))
        );
    }

    private static void write(TransactionContext transaction, GraphChangePlan plan) {
        run(transaction, REMOVE_RELATIONSHIPS, plan.relationshipsToRemove);
        run(transaction, REMOVE_PASSAGES, plan.passagesToRemove);
        run(transaction, UPDATE_PASSAGES, plan.passagesToUpdate);
        run(transaction, CREATE_PASSAGES, plan.passagesToCreate);
        run(transaction, CREATE_CONCEPTS, List.copyOf(plan.conceptsToEnsure));
        run(transaction, UPDATE_CONTAINS, plan.containsToUpdate);
        run(transaction, CREATE_CONTAINS, plan.containsToCreate);
        run(transaction, UPDATE_TRIPLES, plan.triplesToUpdate);
        run(transaction, CREATE_TRIPLES, plan.triplesToCreate);
    }

    private static void run(TransactionContext transaction, String query, Collection<?> rows) {
        if (!rows.isEmpty()) {
            transaction.run(query, Map.<String, Object>of("rows", rows)).consume();
        }
    }

    private static String text(Value value) {
        return value.isNull() ? null : value.asString();
    }

    private static Double number(Value value) {
        return value.isNull() ? null : value.asDouble();
    }
}
