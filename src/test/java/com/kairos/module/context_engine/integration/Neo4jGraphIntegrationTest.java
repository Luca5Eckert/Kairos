package com.kairos.module.context_engine.integration;

import com.kairos.module.context_engine.domain.model.knowledge.KnowledgeTriple;
import com.kairos.module.context_engine.domain.model.knowledge.Passage;
import com.kairos.module.context_engine.domain.model.retrieval.graph.GraphSearchRequest;
import com.kairos.module.context_engine.domain.model.retrieval.seed.GraphSeed;
import com.kairos.module.context_engine.infrastructure.graph.adapter.HippoRagKnowledgeGraphSearchAdapter;
import com.kairos.module.context_engine.infrastructure.graph.adapter.KnowledgeGraphStoreAdapter;
import com.kairos.module.context_engine.infrastructure.graph.executor.KnowledgeGraphGdsExecutor;
import com.kairos.module.context_engine.infrastructure.graph.executor.KnowledgeGraphMutationExecutor;
import com.kairos.module.context_engine.domain.port.graph.KnowledgeGraphUnavailableException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.neo4j.driver.AuthTokens;
import org.neo4j.driver.GraphDatabase;
import org.neo4j.driver.Driver;
import org.neo4j.driver.Session;
import org.testcontainers.containers.Neo4jContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.List;
import java.util.UUID;
import java.time.Duration;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Testcontainers(disabledWithoutDocker = true)
class Neo4jGraphIntegrationTest {

    @Container
    static final Neo4jContainer<?> NEO4J = new Neo4jContainer<>("neo4j:5.26")
            .withAdminPassword("test-password");

    private Driver driver;

    @AfterEach
    void cleanGraph() {
        if (driver != null) {
            try (Session session = driver.session()) {
                session.run("MATCH (n) DETACH DELETE n").consume();
            }
            driver.close();
            driver = null;
        }
    }

    @Test
    void writesPassagesAndTriplesWithUserScopedRelationships() {
        UUID userA = UUID.randomUUID();
        UUID userB = UUID.randomUUID();
        UUID chunkA = UUID.randomUUID();
        UUID chunkB = UUID.randomUUID();
        KnowledgeGraphStoreAdapter store = new KnowledgeGraphStoreAdapter(new KnowledgeGraphMutationExecutor(driver()));

        store.savePassages(List.of(Passage.fromChunkId(chunkA)), userA);
        store.saveAllForChunk(chunkA, userA, List.of(KnowledgeTriple.create("Spring", "USES", "Postgres", Passage.fromChunkId(chunkA), 0.8)));
        store.saveAllForChunk(chunkB, userB, List.of(KnowledgeTriple.create("Secret", "USES", "Other", Passage.fromChunkId(chunkB), 0.9)));

        try (Session session = driver().session()) {
            long visibleContains = session.run("""
                    MATCH (:Passage {user_id: $userId})-[r:CONTAINS]->()
                    WHERE r.user_id = $userId
                    RETURN count(r) AS count
                    """, org.neo4j.driver.Values.parameters("userId", userA.toString()))
                    .single().get("count").asLong();
            long visibleTriples = session.run("""
                    MATCH (:PhraseNode)-[r:TRIPLE]->(:PhraseNode)
                    WHERE r.user_id = $userId
                    RETURN count(r) AS count
                    """, org.neo4j.driver.Values.parameters("userId", userA.toString()))
                    .single().get("count").asLong();

            assertThat(visibleContains).isEqualTo(2);
            assertThat(visibleTriples).isEqualTo(1);
        }
    }

    @Test
    void usesOneNodeForSpellingsThatDifferOnlyInCase() {
        UUID userId = UUID.randomUUID();
        UUID chunkId = UUID.randomUUID();
        KnowledgeGraphStoreAdapter store = new KnowledgeGraphStoreAdapter(new KnowledgeGraphMutationExecutor(driver()));

        store.saveAllForChunk(chunkId, userId, List.of(
                KnowledgeTriple.create("Kafka", "usa", "partição", Passage.fromChunkId(chunkId), 0.8),
                KnowledgeTriple.create("kafka", "tem", "Partição", Passage.fromChunkId(chunkId), 0.8)));

        try (Session session = driver().session()) {
            assertThat(session.run("MATCH (n:PhraseNode) RETURN n.name AS name ORDER BY name")
                    .list(record -> record.get("name").asString())).containsExactly("kafka", "partição");
            assertThat(session.run("MATCH ()-[r:TRIPLE {predicate: 'usa'}]->() RETURN r.subject_name AS name")
                    .single().get("name").asString()).isEqualTo("Kafka");
        }
    }

    @Test
    void tellsThatTheGraphIsUnavailableAndCleansUpPredictablyWhenGdsIsUnavailable() {
        UUID userId = UUID.randomUUID();
        UUID chunkId = UUID.randomUUID();
        KnowledgeGraphGdsExecutor executor = new KnowledgeGraphGdsExecutor(driver(), Duration.ofSeconds(30));
        HippoRagKnowledgeGraphSearchAdapter search = new HippoRagKnowledgeGraphSearchAdapter(executor, 5, 0.85, 0.001, 600_000, Duration.ofSeconds(30), new SimpleMeterRegistry());

        assertThatThrownBy(() -> search.expandKnowledge(
                GraphSearchRequest.from(userId, List.of(GraphSeed.passage(chunkId, 1.0)), 10)))
                .isInstanceOf(KnowledgeGraphUnavailableException.class);
        assertThatCode(search::cleanupOrphanProjections).doesNotThrowAnyException();
    }

    private Driver driver() {
        if (driver == null) {
            driver = GraphDatabase.driver(NEO4J.getBoltUrl(), AuthTokens.basic("neo4j", NEO4J.getAdminPassword()));
        }
        return driver;
    }
}
