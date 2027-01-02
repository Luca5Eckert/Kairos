package com.kairos.module.context_engine.integration;

import com.kairos.GraphRebuildApplication;
import com.kairos.module.context_engine.application.command.RebuildGraphProjectionCommand;
import com.kairos.module.context_engine.application.use_case.RebuildGraphProjectionUseCase;
import com.kairos.module.context_engine.domain.model.knowledge.KnowledgeTriple;
import com.kairos.module.context_engine.domain.model.knowledge.Passage;
import com.kairos.module.context_engine.domain.model.projection.ElementChanges;
import com.kairos.module.context_engine.domain.model.projection.RebuildReport;
import com.kairos.module.context_engine.domain.model.projection.RebuildScope;
import com.kairos.module.context_engine.infrastructure.graph.adapter.KnowledgeGraphStoreAdapter;
import com.kairos.module.context_engine.infrastructure.graph.executor.KnowledgeGraphMutationExecutor;
import com.kairos.module.context_engine.infrastructure.graph.projection.Neo4jGraphProjectionStore;
import com.kairos.module.context_engine.infrastructure.relational.repository.projection.JdbcProjectionSourceRepository;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.neo4j.driver.AuthTokens;
import org.neo4j.driver.Driver;
import org.neo4j.driver.GraphDatabase;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.Neo4jContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Every test makes the two databases disagree and checks what the rebuild leaves in the graph. */
@Testcontainers(disabledWithoutDocker = true)
class GraphRebuildIntegrationTest {

    private static final RebuildScope ALL = new RebuildScope.Everything();

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("pgvector/pgvector:pg16")
            .withDatabaseName("kairos")
            .withUsername("kairos")
            .withPassword("kairos");

    @Container
    static final Neo4jContainer<?> NEO4J = new Neo4jContainer<>("neo4j:5.26")
            .withAdminPassword("test-password");

    private static Driver driver;
    private static JdbcTemplate jdbc;
    private static TransactionTemplate transaction;
    private static RebuildGraphProjectionUseCase useCase;
    /** Writes to the graph as the ingestion does. */
    private static KnowledgeGraphStoreAdapter ingestion;

    private final UUID userId = UUID.randomUUID();

    @BeforeAll
    static void connect() {
        var dataSource = new DriverManagerDataSource(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
        Flyway.configure().dataSource(dataSource).load().migrate();
        jdbc = new JdbcTemplate(dataSource);
        transaction = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
        driver = GraphDatabase.driver(NEO4J.getBoltUrl(), AuthTokens.basic("neo4j", NEO4J.getAdminPassword()));
        useCase = new RebuildGraphProjectionUseCase(
                new JdbcProjectionSourceRepository(new NamedParameterJdbcTemplate(dataSource)),
                new Neo4jGraphProjectionStore(driver), transaction);
        ingestion = new KnowledgeGraphStoreAdapter(new KnowledgeGraphMutationExecutor(driver));
    }

    @AfterAll
    static void disconnect() {
        driver.close();
    }

    @BeforeEach
    void clean() {
        jdbc.update("DELETE FROM sources");
        cypher("MATCH (n) DETACH DELETE n");
    }

    @Test
    void rebuildsALostGraphExactlyAsTheIngestionWroteIt() {
        UUID source = source(userId);
        UUID first = chunk(source, 0, "COMPLETED");
        UUID second = chunk(source, 1, "COMPLETED");
        triple(first, "Kafka", "usa", "partição", 0.8);
        triple(first, "kafka", "garante", "ordem", 0.6);
        triple(second, "ordem", "depende de", "Partição", 0.5);
        ingestion.savePassages(List.of(Passage.fromChunkId(first), Passage.fromChunkId(second)), userId);
        ingestion.saveAllForChunk(first, userId, List.of(
                KnowledgeTriple.create("Kafka", "usa", "partição", Passage.fromChunkId(first), 0.8),
                KnowledgeTriple.create("kafka", "garante", "ordem", Passage.fromChunkId(first), 0.6)));
        ingestion.saveAllForChunk(second, userId, List.of(
                KnowledgeTriple.create("ordem", "depende de", "Partição", Passage.fromChunkId(second), 0.5)));
        List<String> original = snapshot();

        assertThat(run(ALL, false).changes().isEmpty()).isTrue();
        assertThat(snapshot()).isEqualTo(original);

        cypher("MATCH (n) DETACH DELETE n");
        RebuildReport rebuilt = run(ALL, false);

        assertThat(rebuilt.isComplete()).isTrue();
        assertThat(rebuilt.chunks()).isEqualTo(2);
        assertThat(rebuilt.changes().triples()).isEqualTo(new ElementChanges(3, 0, 0));
        assertThat(snapshot()).isEqualTo(original);

        assertThat(run(ALL, false).changes().isEmpty()).isTrue();
        assertThat(snapshot()).isEqualTo(original);
    }

    @Test
    void createsThePassageOfChunksWithoutTriples() {
        UUID source = source(userId);
        UUID completed = chunk(source, 0, "COMPLETED");
        UUID failed = chunk(source, 1, "FAILED");

        run(new RebuildScope.OneSource(source), false);

        assertThat(cypher("MATCH (p:Passage) RETURN p.chunkId + ' ' + p.user_id AS value"))
                .containsExactlyInAnyOrder(completed + " " + userId, failed + " " + userId);
    }

    @Test
    void fixesDivergences() {
        UUID chunk = chunk(source(userId), 0, "COMPLETED");
        triple(chunk, "kafka", "usa", "tópico", 0.8);
        triple(chunk, "kafka", "garante", "ordem", 0.6);
        run(ALL, false);
        List<String> expected = snapshot();
        cypher("MATCH ()-[r:TRIPLE {predicate: 'usa'}]->() SET r.weight = 0.1");
        cypher("MATCH ()-[r:TRIPLE {predicate: 'garante'}]->() DELETE r");
        cypher("MATCH (:Passage)-[r:CONTAINS]->(:PhraseNode {name: 'ordem'}) DELETE r");
        cypher("MATCH (p:Passage) SET p.user_id = 'someone-else'");
        ingestion.saveAllForChunk(chunk, userId, List.of(
                KnowledgeTriple.create("obsoleto", "não existe", "mais", Passage.fromChunkId(chunk), 1)));
        cypher("MATCH (p:Passage) SET p.user_id = 'someone-else'");
        List<String> broken = snapshot();

        RebuildReport found = run(ALL, true);

        assertThat(snapshot()).isEqualTo(broken);
        assertThat(found.changes().passages()).isEqualTo(new ElementChanges(0, 1, 0));
        assertThat(found.changes().contains()).isEqualTo(new ElementChanges(1, 0, 2));
        assertThat(found.changes().triples()).isEqualTo(new ElementChanges(1, 1, 1));

        assertThat(run(ALL, false).changes()).isEqualTo(found.changes());
        assertThat(snapshot()).isEqualTo(expected);
    }

    @Test
    void keepsOneRelationshipWhenTheGraphHasRepeatedNodes() {
        UUID chunk = chunk(source(userId), 0, "COMPLETED");
        triple(chunk, "kafka", "usa", "tópico", 0.8);
        cypher("CREATE (:PhraseNode {name: 'kafka'}), (:PhraseNode {name: 'kafka'})");
        cypher("UNWIND [1, 2] AS i CREATE (:Passage {chunkId: '" + chunk + "', user_id: '" + userId + "'})");

        run(ALL, false);

        assertThat(cypher("MATCH (p:Passage) RETURN p.chunkId AS value")).hasSize(1);
        assertThat(cypher("MATCH ()-[r:TRIPLE]->() RETURN r.predicate AS value")).hasSize(1);
        assertThat(cypher("MATCH (:Passage)-[r:CONTAINS]->(n) RETURN n.name AS value")).hasSize(2);
        assertThat(run(ALL, false).changes().isEmpty()).isTrue();
    }

    @Test
    void keepsTheWeightOfTriplesCreatedBeforePostgresStoredIt() {
        UUID chunk = chunk(source(userId), 0, "COMPLETED");
        triple(chunk, "kafka", "usa", "tópico", null);
        ingestion.saveAllForChunk(chunk, userId, List.of(
                KnowledgeTriple.create("kafka", "usa", "tópico", Passage.fromChunkId(chunk), 0.4)));

        assertThat(run(ALL, false).changes().isEmpty()).isTrue();

        cypher("MATCH ()-[r:TRIPLE]->() DELETE r");
        assertThat(run(ALL, false).changes().unknownWeights()).isEqualTo(1);
        assertThat(cypher("MATCH ()-[r:TRIPLE]->() RETURN toString(r.weight) AS value")).containsExactly("1.0");
    }

    @Test
    void leavesOutInvalidTriples() {
        UUID chunk = chunk(source(userId), 0, "FAILED");
        triple(chunk, " ", "usa", "tópico", 0.8);
        triple(chunk, "kafka", "usa", "tópico", 0.8);

        RebuildReport report = run(ALL, false);

        assertThat(report.invalidTriples()).isEqualTo(1);
        assertThat(report.changes().triples().created()).isEqualTo(1);
    }

    @Test
    void userScopeDoesNotTouchOtherUsers() {
        UUID otherUser = UUID.randomUUID();
        UUID chunk = chunk(source(userId), 0, "COMPLETED");
        UUID otherChunk = chunk(source(otherUser), 0, "COMPLETED");
        triple(chunk, "kafka", "usa", "tópico", 0.8);
        triple(otherChunk, "kafka", "usa", "tópico", 0.3);
        obsolete(userId);
        UUID otherObsolete = obsolete(otherUser);

        run(new RebuildScope.OneUser(userId), false);

        assertThat(cypher("MATCH (p:Passage) RETURN p.chunkId AS value"))
                .containsExactlyInAnyOrder(chunk.toString(), otherObsolete.toString());
        assertThat(cypher("MATCH ()-[r:TRIPLE]->() RETURN r.chunk_id AS value"))
                .containsExactlyInAnyOrder(chunk.toString(), otherObsolete.toString());

        run(ALL, false);

        assertThat(cypher("MATCH (:PhraseNode {name: 'kafka'})-[r:TRIPLE]->() RETURN r.user_id + toString(r.weight) AS value"))
                .containsExactlyInAnyOrder(userId + "0.8", otherUser + "0.3");
        assertThat(cypher("MATCH (p:Passage) RETURN p.chunkId AS value"))
                .containsExactlyInAnyOrder(chunk.toString(), otherChunk.toString());
    }

    @Test
    void removesObsoleteChunksInPagesAndKeepsTheConcepts() {
        for (int i = 0; i < 5; i++) {
            obsolete(userId);
        }
        cypher("MATCH (p:Passage) WITH p LIMIT 1 DETACH DELETE p");

        RebuildReport found = run(ALL, true);
        assertThat(cypher("MATCH ()-[r:TRIPLE]->() RETURN r.chunk_id AS value")).hasSize(5);

        assertThat(run(ALL, false).changes()).isEqualTo(found.changes());
        assertThat(found.changes().triples().removed()).isEqualTo(5);
        assertThat(cypher("MATCH (p:Passage) RETURN p.chunkId AS value")).isEmpty();
        assertThat(cypher("MATCH ()-[r]->() RETURN type(r) AS value")).isEmpty();
        assertThat(cypher("MATCH (n:PhraseNode) RETURN n.name AS value")).containsExactlyInAnyOrder("antigo", "conceito");
    }

    @Test
    void skipsSourcesBeingProcessed() {
        UUID busy = source(userId);
        chunk(busy, 0, "COMPLETED");
        chunk(busy, 1, "PROCESSING");
        UUID ready = chunk(source(userId), 0, "COMPLETED");

        RebuildReport report = run(ALL, false);

        assertThat(report.busy()).isEqualTo(1);
        assertThat(report.isComplete()).isFalse();
        assertThat(cypher("MATCH (p:Passage) RETURN p.chunkId AS value")).containsExactly(ready.toString());
    }

    @Test
    void waitsForTheLockThatClaimsChunks() throws Exception {
        UUID source = source(userId);
        UUID chunk = chunk(source, 0, "FAILED");

        CompletableFuture<RebuildReport> rebuild = transaction.execute(status -> {
            jdbc.queryForList("SELECT id FROM sources WHERE id = ? FOR NO KEY UPDATE", source);
            var running = CompletableFuture.supplyAsync(() -> run(ALL, false));
            assertThatThrownBy(() -> running.get(2, TimeUnit.SECONDS)).isInstanceOf(TimeoutException.class);
            jdbc.update("UPDATE chunks SET processing_status = 'PROCESSING' WHERE id = ?", chunk);
            return running;
        });

        assertThat(rebuild.get(30, TimeUnit.SECONDS).busy()).isEqualTo(1);
    }

    @Test
    void resumesAfterASource() {
        for (int i = 0; i < 3; i++) {
            chunk(source(userId), 0, "COMPLETED");
        }
        List<UUID> sources = jdbc.queryForList("SELECT id FROM sources ORDER BY id", UUID.class);

        RebuildReport report = useCase.execute(
                new RebuildGraphProjectionCommand(ALL, false, 2, sources.getFirst()));

        assertThat(report.reconciled()).isEqualTo(2);
        assertThat(cypher("MATCH (p:Passage) RETURN p.chunkId AS value")).hasSize(2);
    }

    @Test
    void commandRunsWithOnlyTheTwoDatabases() {
        UUID source = source(userId);
        chunk(source, 0, "COMPLETED");
        String[] databases = {
                "--spring.datasource.url=" + POSTGRES.getJdbcUrl(),
                "--spring.datasource.username=" + POSTGRES.getUsername(),
                "--spring.datasource.password=" + POSTGRES.getPassword(),
                "--spring.neo4j.uri=" + NEO4J.getBoltUrl(),
                "--spring.neo4j.authentication.username=neo4j",
                "--spring.neo4j.authentication.password=" + NEO4J.getAdminPassword()
        };

        assertThat(GraphRebuildApplication.run(new String[]{"--source=" + source}, databases))
                .isEqualTo(GraphRebuildApplication.COMPLETE);
        assertThat(cypher("MATCH (p:Passage) RETURN p.chunkId AS value")).hasSize(1);
        assertThat(GraphRebuildApplication.run(new String[]{"--source=" + UUID.randomUUID()}, databases))
                .isEqualTo(GraphRebuildApplication.INCOMPLETE);
    }

    private static RebuildReport run(RebuildScope scope, boolean dryRun) {
        return useCase.execute(new RebuildGraphProjectionCommand(scope, dryRun, 2, null));
    }

    private static UUID source(UUID authorId) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO sources (id, title, content, author_id) VALUES (?, 'title', 'content', ?)", id, authorId);
        return id;
    }

    private static UUID chunk(UUID sourceId, int index, String status) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO chunks (id, source_id, content, chunk_index, processing_status) VALUES (?, ?, 'text', ?, ?)",
                id, sourceId, index, status);
        return id;
    }

    private static void triple(UUID chunkId, String subject, String predicate, String object, Double weight) {
        jdbc.update("""
                INSERT INTO triples (key, subject, predicate, object, weight, chunk_id, embedding)
                VALUES (?, ?, ?, ?, ?, ?, array_fill(0, ARRAY[384])::vector)
                """, chunkId + ":" + subject + "-" + predicate + "-" + object, subject, predicate, object, weight, chunkId);
    }

    /** Writes to the graph a chunk that PostgreSQL does not have. */
    private static UUID obsolete(UUID userId) {
        UUID chunkId = UUID.randomUUID();
        ingestion.saveAllForChunk(chunkId, userId, List.of(
                KnowledgeTriple.create("antigo", "era", "conceito", Passage.fromChunkId(chunkId), 1)));
        return chunkId;
    }

    /** Every passage and relationship with all the properties, without the ids that Neo4j generates. */
    private static List<String> snapshot() {
        return cypher("""
                CALL {
                    MATCH (p:Passage) RETURN 'P ' + p.chunkId + ' ' + p.user_id AS value
                    UNION ALL
                    MATCH (p:Passage)-[r:CONTAINS]->(n:PhraseNode)
                    RETURN 'C ' + p.chunkId + ' ' + n.name + ' ' + r.user_id + ' ' + toString(r.weight) AS value
                    UNION ALL
                    MATCH (s:PhraseNode)-[r:TRIPLE]->(o:PhraseNode)
                    RETURN 'T ' + r.chunk_id + ' ' + s.name + ' ' + r.predicate + ' ' + o.name + ' ' + r.user_id + ' '
                           + r.subject_name + ' ' + r.object_name + ' ' + toString(r.weight) AS value
                }
                RETURN value ORDER BY value
                """);
    }

    private static List<String> cypher(String query) {
        try (var session = driver.session()) {
            return session.run(query).list(row -> row.get("value").asString());
        }
    }
}
