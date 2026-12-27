package com.kairos.module.context_engine.integration;

import com.kairos.module.context_engine.application.query.SearchSourceQuery;
import com.kairos.module.context_engine.application.use_case.SearchSourceUseCase;
import com.kairos.module.context_engine.domain.model.SearchResult;
import com.kairos.module.context_engine.domain.model.content.Chunk;
import com.kairos.module.context_engine.domain.model.content.Source;
import com.kairos.module.context_engine.domain.model.retrieval.source.RetrievalMode;
import com.kairos.module.context_engine.domain.model.retrieval.source.RetrievalSource;
import com.kairos.module.context_engine.domain.port.repository.HistoryRepository;
import com.kairos.module.context_engine.domain.port.semantic.SemanticSearch;
import com.kairos.module.context_engine.infrastructure.config.RetrievalProperties;
import com.kairos.module.context_engine.infrastructure.graph.adapter.HippoRagKnowledgeGraphSearchAdapter;
import com.kairos.module.context_engine.infrastructure.graph.executor.KnowledgeGraphGdsExecutor;
import com.kairos.module.context_engine.infrastructure.relational.repository.chunk.SpringChunkRepositoryAdapter;
import com.kairos.module.context_engine.infrastructure.relational.repository.history.SpringHistoryRepositoryAdapter;
import com.kairos.module.context_engine.infrastructure.relational.repository.source.SpringSourceRepositoryAdapter;
import com.kairos.module.context_engine.infrastructure.relational.semantic.SemanticSearchAdapter;
import com.kairos.share.security.context.RequestContext;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.neo4j.driver.AuthTokens;
import org.neo4j.driver.Config;
import org.neo4j.driver.Driver;
import org.neo4j.driver.GraphDatabase;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/** Searches with a real PostgreSQL and a Neo4j that does not answer. */
@SpringBootTest(classes = DenseFallbackIntegrationTest.IntegrationApplication.class,
        properties = "spring.jpa.hibernate.ddl-auto=validate")
@Import({
        SpringSourceRepositoryAdapter.class,
        SpringChunkRepositoryAdapter.class,
        SpringHistoryRepositoryAdapter.class,
        SemanticSearchAdapter.class
})
@Testcontainers(disabledWithoutDocker = true)
@Transactional
class DenseFallbackIntegrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("pgvector/pgvector:pg16");

    @Autowired private SpringSourceRepositoryAdapter sourceRepository;
    @Autowired private SpringChunkRepositoryAdapter chunkRepository;
    @Autowired private HistoryRepository historyRepository;
    @Autowired private SemanticSearch semanticSearch;

    @DynamicPropertySource
    static void postgresProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Test
    void answersOnlyWithTheChunksOfTheUserWhenNeo4jIsDown() {
        UUID userId = UUID.randomUUID();
        UUID chunkId = store(userId, "The outbox avoids lost events.");
        store(UUID.randomUUID(), "Secret of another user.");
        Config config = Config.builder().withMaxTransactionRetryTime(100, TimeUnit.MILLISECONDS).build();

        try (Driver driver = GraphDatabase.driver("bolt://localhost:1", AuthTokens.none(), config)) {
            var graphSearch = new HippoRagKnowledgeGraphSearchAdapter(
                    new KnowledgeGraphGdsExecutor(driver, Duration.ofSeconds(1)),
                    20, 0.85, 0.001, 600_000, Duration.ofSeconds(30), new SimpleMeterRegistry());
            var useCase = new SearchSourceUseCase(text -> vector(), graphSearch, semanticSearch,
                    (question, candidates, limit) -> List.of(),
                    () -> new RequestContext(userId, "user@example.com", List.of()),
                    historyRepository, new RetrievalProperties(0, 0, 0, 0, 0, 0));

            SearchResult result = useCase.execute(new SearchSourceQuery("What does the outbox avoid?"));

            assertThat(result.mode()).isEqualTo(RetrievalMode.GRAPH_UNAVAILABLE);
            assertThat(result.chunks()).singleElement().satisfies(ranked -> {
                assertThat(ranked.chunk().getId()).isEqualTo(chunkId);
                assertThat(ranked.source()).isEqualTo(RetrievalSource.DENSE_FALLBACK);
            });
            assertThat(historyRepository.findAnswerByIdAndUserId(result.answerId(), userId).orElseThrow()
                    .snapshot().retrievalMode()).isEqualTo("GRAPH_UNAVAILABLE");
        }
    }

    private UUID store(UUID authorId, String content) {
        Source source = new Source(UUID.randomUUID(), "Title", content, authorId);
        sourceRepository.save(source);
        Chunk chunk = Chunk.create(source, content, 0);
        chunk.addEmbedding(vector());
        chunkRepository.save(chunk);
        return chunk.getId();
    }

    private static float[] vector() {
        float[] vector = new float[384];
        Arrays.fill(vector, 0.1f);
        return vector;
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @EntityScan(basePackages = "com.kairos.module.context_engine.infrastructure.relational.entity")
    @EnableJpaRepositories(basePackages = "com.kairos.module.context_engine.infrastructure.relational.repository")
    static class IntegrationApplication {
    }
}
