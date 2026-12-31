package com.kairos.module.context_engine.integration;

import com.kairos.module.context_engine.domain.model.history.Answer;
import com.kairos.module.context_engine.domain.model.history.AnswerSnapshot;
import com.kairos.module.context_engine.domain.model.history.HistoryPageRequest;
import com.kairos.module.context_engine.domain.model.history.Question;
import com.kairos.module.context_engine.domain.port.repository.HistoryRepository;
import com.kairos.module.context_engine.infrastructure.relational.entity.AnswerEntity;
import com.kairos.module.context_engine.infrastructure.relational.entity.QuestionEntity;
import com.kairos.module.context_engine.infrastructure.relational.repository.history.JpaAnswerRepository;
import com.kairos.module.context_engine.infrastructure.relational.repository.history.JpaQuestionRepository;
import com.kairos.module.context_engine.infrastructure.relational.repository.history.SpringHistoryRepositoryAdapter;
import jakarta.persistence.EntityManager;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(classes = HistoryPersistenceIntegrationTest.IntegrationApplication.class,
        properties = "spring.jpa.hibernate.ddl-auto=validate")
@Import(SpringHistoryRepositoryAdapter.class)
@Testcontainers(disabledWithoutDocker = true)
@Transactional
class HistoryPersistenceIntegrationTest {
    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("pgvector/pgvector:pg16")
            .withDatabaseName("kairos")
            .withUsername("kairos")
            .withPassword("kairos");

    @Autowired private Flyway flyway;
    @Autowired private HistoryRepository historyRepository;
    @Autowired private EntityManager entityManager;

    @DynamicPropertySource
    static void postgresProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Test
    void pagesQuestionsAndAnswersWithUserScopeAndDeterministicDescendingOrder() {
        UUID userId = UUID.randomUUID();
        UUID otherUserId = UUID.randomUUID();
        Instant older = Instant.parse("2026-01-01T00:00:00Z");
        Instant newer = Instant.parse("2026-01-02T00:00:00Z");
        Question first = new Question(UUID.randomUUID(), userId, "older", older);
        Question second = new Question(UUID.randomUUID(), userId, "newer", newer);
        Question foreign = new Question(UUID.randomUUID(), otherUserId, "foreign", newer);
        historyRepository.saveQuestion(first);
        historyRepository.saveQuestion(second);
        historyRepository.saveQuestion(foreign);

        AnswerSnapshot snapshot = new AnswerSnapshot("hipporag-2",
                new AnswerSnapshot.RetrievalParameters(10, 30, 10, 20, 0.45, 0.85), List.of(), List.of(), List.of(), List.of(), "NO_CANDIDATES");
        Answer olderAnswer = new Answer(UUID.randomUUID(), second.id(), 1, snapshot, older);
        Answer newerAnswer = new Answer(UUID.randomUUID(), second.id(), 1, snapshot, newer);
        historyRepository.saveAnswer(olderAnswer);
        historyRepository.saveAnswer(newerAnswer);
        entityManager.flush();
        entityManager.clear();

        assertThat(flyway.info().current().getVersion().getVersion()).isEqualTo("10");
        assertThat(historyRepository.findQuestionsByUserId(userId, new HistoryPageRequest(0, 20)).content())
                .extracting(question -> question.id())
                .containsExactly(second.id(), first.id());
        assertThat(historyRepository.findAnswersByQuestionIdAndUserId(second.id(), userId,
                new HistoryPageRequest(0, 1)))
                .satisfies(page -> {
                    assertThat(page.content()).extracting(Answer::id).containsExactly(newerAnswer.id());
                    assertThat(page.totalElements()).isEqualTo(2);
                });
        assertThat(historyRepository.findAnswersByQuestionIdAndUserId(second.id(), otherUserId,
                new HistoryPageRequest(0, 20)).content()).isEmpty();
    }

    @Test
    void reusesTheQuestionOfTheSameUserAndTellsWhenTheLatestAnswerIsEmpty() {
        UUID userId = UUID.randomUUID();
        Question stored = historyRepository.saveQuestion(Question.create(userId, "How does Kafka work?"));
        Question repeated = historyRepository.saveQuestion(Question.create(userId, " how does  kafka WORK "));
        Question foreign = historyRepository.saveQuestion(Question.create(UUID.randomUUID(), "How does Kafka work?"));
        AnswerSnapshot empty = new AnswerSnapshot("hipporag-2",
                new AnswerSnapshot.RetrievalParameters(10, 30, 10, 20, 0.45, 0.85),
                List.of(), List.of(), List.of(), List.of(), "NO_CANDIDATES");

        assertThat(repeated.id()).isEqualTo(stored.id());
        assertThat(foreign.id()).isNotEqualTo(stored.id());
        assertThat(historyRepository.findQuestionHistoryByIdAndUserId(stored.id(), userId).orElseThrow().hasAnswer())
                .isNull();

        historyRepository.saveAnswer(Answer.create(stored.id(), empty));
        entityManager.flush();
        entityManager.clear();

        assertThat(historyRepository.findQuestionHistoryByIdAndUserId(stored.id(), userId).orElseThrow().hasAnswer())
                .isFalse();
    }

    @Test
    void doesNotSayThereIsNoAnswerWhenTheGraphWasUnavailable() {
        UUID userId = UUID.randomUUID();
        Question question = historyRepository.saveQuestion(Question.create(userId, "What is a saga?"));
        historyRepository.saveAnswer(Answer.create(question.id(), new AnswerSnapshot("hipporag-2",
                new AnswerSnapshot.RetrievalParameters(10, 30, 10, 20, 0.45, 0.85),
                List.of(), List.of(), List.of(), List.of(), "GRAPH_UNAVAILABLE")));
        entityManager.flush();
        entityManager.clear();

        assertThat(historyRepository.findQuestionHistoryByIdAndUserId(question.id(), userId).orElseThrow().hasAnswer())
                .isNull();
    }

    @Test
    void storesOneQuestionWhenEqualSearchesRunAtTheSameTime() throws Exception {
        UUID userId = UUID.randomUUID();
        List<Callable<UUID>> searches = Collections.nCopies(8,
                () -> historyRepository.saveQuestion(Question.create(userId, "What is an outbox?")).id());

        Set<UUID> questionIds = new HashSet<>();
        try (ExecutorService executor = Executors.newFixedThreadPool(searches.size())) {
            for (Future<UUID> search : executor.invokeAll(searches)) {
                questionIds.add(search.get());
            }
        }

        assertThat(questionIds).hasSize(1);
        assertThat(historyRepository.findQuestionsByUserId(userId, new HistoryPageRequest(0, 20)).totalElements())
                .isEqualTo(1);
    }

    @Test
    void readsAnAnswerStoredWithSchemaVersion1() {
        UUID userId = UUID.randomUUID();
        UUID answerId = UUID.randomUUID();
        Question question = historyRepository.saveQuestion(Question.create(userId, "Old question"));
        entityManager.createNativeQuery("""
                        INSERT INTO answers (id, question_id, schema_version, snapshot, created_at)
                        VALUES (?1, ?2, 1, cast(?3 AS jsonb), now())
                        """)
                .setParameter(1, answerId)
                .setParameter(2, question.id())
                .setParameter(3, """
                        {
                          "retrievalVersion": "hipporag-2",
                          "parameters": {"semanticAnchorLimit": 10, "tripleCandidateLimit": 30,
                                         "recognitionSeedLimit": 10, "graphPassageLimit": 20,
                                         "seedMinScore": 0.45, "seedRelativeThreshold": 0.85},
                          "seeds": [],
                          "rankedPassages": [{"chunkId": "00000000-0000-0000-0000-000000000001",
                                              "sourceId": "00000000-0000-0000-0000-000000000002",
                                              "content": "Old passage", "rank": 1, "finalScore": 0.9,
                                              "denseScore": null, "graphScore": 0.9, "retrievalSource": "GRAPH"}],
                          "activatedTriples": []
                        }
                        """)
                .executeUpdate();

        Answer answer = historyRepository.findAnswerByIdAndUserId(answerId, userId).orElseThrow();

        assertThat(answer.schemaVersion()).isEqualTo(1);
        assertThat(answer.snapshot().path()).isEmpty();
        assertThat(answer.snapshot().rankedPassages().getFirst().content()).isEqualTo("Old passage");
        assertThat(answer.snapshot().rankedPassages().getFirst().sourceTitle()).isNull();
        assertThat(historyRepository.findQuestionHistoryByIdAndUserId(question.id(), userId).orElseThrow().hasAnswer())
                .isTrue();
    }

    @Test
    void mergesRepeatedQuestionsWithoutLosingAnswers() {
        String schema = "merge_test";
        var jdbc = new JdbcTemplate(new DriverManagerDataSource(
                POSTGRES.getJdbcUrl() + "&currentSchema=" + schema + ",public",
                POSTGRES.getUsername(), POSTGRES.getPassword()));
        var configuration = Flyway.configure()
                .dataSource(jdbc.getDataSource())
                .schemas(schema);
        configuration.target("6").load().migrate();
        UUID userId = UUID.randomUUID();
        UUID oldest = UUID.randomUUID();
        UUID repeated = UUID.randomUUID();
        for (UUID questionId : List.of(oldest, repeated)) {
            jdbc.update("INSERT INTO questions (id, user_id, text, created_at) VALUES (?, ?, ?, now() + ? * interval '1 day')",
                    questionId, userId, questionId.equals(oldest) ? "What is RAG?" : "what is rag", questionId.equals(oldest) ? 0 : 1);
            jdbc.update("INSERT INTO answers (id, question_id, schema_version, snapshot, created_at) VALUES (?, ?, 1, '{}', now())",
                    UUID.randomUUID(), questionId);
        }

        configuration.target("latest").load().migrate();

        assertThat(jdbc.queryForList("SELECT id FROM questions", UUID.class)).containsExactly(oldest);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM answers WHERE question_id = ?", Integer.class, oldest))
                .isEqualTo(2);
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @EntityScan(basePackageClasses = {QuestionEntity.class, AnswerEntity.class})
    @EnableJpaRepositories(basePackageClasses = {JpaQuestionRepository.class, JpaAnswerRepository.class})
    static class IntegrationApplication {
    }
}
