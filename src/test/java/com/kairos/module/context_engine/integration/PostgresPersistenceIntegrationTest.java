package com.kairos.module.context_engine.integration;

import com.kairos.module.context_engine.domain.model.content.Chunk;
import com.kairos.module.context_engine.domain.model.content.ChunkProcessingStatus;
import com.kairos.module.context_engine.domain.model.content.Source;
import com.kairos.module.context_engine.domain.model.content.SourceSegment;
import com.kairos.module.context_engine.domain.model.content.TripleExtracted;
import com.kairos.module.context_engine.domain.model.retrieval.ranking.ScoredPassage;
import com.kairos.module.context_engine.domain.model.history.Answer;
import com.kairos.module.context_engine.domain.model.history.AnswerSnapshot;
import com.kairos.module.context_engine.domain.model.history.Question;
import com.kairos.module.context_engine.domain.port.repository.HistoryRepository;
import com.kairos.module.context_engine.infrastructure.relational.repository.chunk.JpaChunkRepository;
import com.kairos.module.context_engine.infrastructure.relational.repository.chunk.SpringChunkRepositoryAdapter;
import com.kairos.module.context_engine.infrastructure.relational.repository.source.SpringSourceRepositoryAdapter;
import com.kairos.module.context_engine.infrastructure.relational.repository.triple.SpringTripleRepositoryAdapter;
import com.kairos.module.context_engine.infrastructure.relational.repository.history.SpringHistoryRepositoryAdapter;
import com.kairos.module.context_engine.infrastructure.relational.semantic.SemanticSearchAdapter;
import jakarta.persistence.EntityManager;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(
        classes = PostgresPersistenceIntegrationTest.IntegrationApplication.class,
        properties = "spring.jpa.hibernate.ddl-auto=validate"
)
@Import({
        SemanticSearchAdapter.class,
        SpringSourceRepositoryAdapter.class,
        SpringChunkRepositoryAdapter.class,
        SpringTripleRepositoryAdapter.class,
        SpringHistoryRepositoryAdapter.class
})
@Testcontainers(disabledWithoutDocker = true)
@Transactional
class PostgresPersistenceIntegrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("pgvector/pgvector:pg16")
            .withDatabaseName("kairos")
            .withUsername("kairos")
            .withPassword("kairos");

    @Autowired
    private Flyway flyway;

    @Autowired
    private SpringSourceRepositoryAdapter sourceRepository;

    @Autowired
    private SpringChunkRepositoryAdapter chunkRepository;

    @Autowired
    private SpringTripleRepositoryAdapter tripleRepository;

    @Autowired
    private SemanticSearchAdapter semanticSearch;

    @Autowired
    private HistoryRepository historyRepository;

    @Autowired
    private JpaChunkRepository jpaChunkRepository;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @DynamicPropertySource
    static void postgresProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @AfterEach
    void clearPersistenceContext() {
        entityManager.clear();
    }

    @Test
    void appliesLatestMigrationBeforeJpaValidation() {
        assertThat(flyway.info().current().getVersion().getVersion()).isEqualTo("10");
    }

    @Test
    void persistsVector384AndKeepsSemanticResultsScopedAndOrderedBySimilarity() {
        UUID authorA = UUID.randomUUID();
        UUID authorB = UUID.randomUUID();
        Source sourceA = source(authorA, "A");
        Source sourceB = source(authorB, "B");
        sourceRepository.save(sourceA);
        sourceRepository.save(sourceB);

        assertThat(sourceRepository.findByAuthorIdAndTitleAndContent(authorA, sourceA.getTitle(), sourceA.getContent()))
                .map(Source::getId)
                .contains(sourceA.getId());

        Chunk closest = chunk(sourceA, "closest", vector(1f, 0f));
        Chunk second = chunk(sourceA, "second", 1, vector(0.8f, 0.6f));
        Chunk foreign = chunk(sourceB, "foreign", vector(1f, 0f));
        chunkRepository.save(closest);
        chunkRepository.save(second);
        chunkRepository.save(foreign);
        entityManager.flush();
        entityManager.clear();

        assertThat(jpaChunkRepository.findById(closest.getId()).orElseThrow().getEmbedding())
                .hasSize(384)
                .containsExactly(closest.getEmbedding());

        assertThat(semanticSearch.findPassageCandidate(vector(1f, 0f), authorA, 10))
                .extracting(candidate -> candidate.chunkId())
                .containsExactly(closest.getId(), second.getId());
    }

    @Test
    void hydratesOnlyRequestedUsersChunksAndPreservesGraphScoreOrder() {
        UUID authorA = UUID.randomUUID();
        UUID authorB = UUID.randomUUID();
        Source sourceA = source(authorA, "A");
        Source sourceB = source(authorB, "B");
        sourceRepository.save(sourceA);
        sourceRepository.save(sourceB);
        Chunk first = chunk(sourceA, "first", vector(1f, 0f));
        Chunk foreign = chunk(sourceB, "foreign", vector(1f, 0f));
        chunkRepository.save(first);
        chunkRepository.save(foreign);
        entityManager.flush();

        assertThat(semanticSearch.hydrateAndRankChunks(List.of(
                new ScoredPassage(foreign.getId(), 0.99),
                new ScoredPassage(first.getId(), 0.70)
        ), authorA))
                .singleElement()
                .satisfies(ranked -> {
                    assertThat(ranked.chunk().getId()).isEqualTo(first.getId());
                    assertThat(ranked.rank()).isEqualTo(1);
                    assertThat(ranked.score()).isEqualTo(0.70);
                });
    }

    @Test
    void persistsTriplesAndFiltersVectorSearchByAuthor() {
        UUID authorA = UUID.randomUUID();
        UUID authorB = UUID.randomUUID();
        Source sourceA = source(authorA, "A");
        Source sourceB = source(authorB, "B");
        sourceRepository.save(sourceA);
        sourceRepository.save(sourceB);
        Chunk chunkA = chunk(sourceA, "A chunk", vector(1f, 0f));
        Chunk chunkB = chunk(sourceB, "B chunk", vector(1f, 0f));
        chunkRepository.save(chunkA);
        chunkRepository.save(chunkB);
        tripleRepository.saveAll(List.of(triple("spring", "USES", "postgres", chunkA, vector(1f, 0f))));
        tripleRepository.saveAll(List.of(triple("secret", "USES", "other", chunkB, vector(1f, 0f))));
        entityManager.flush();
        entityManager.clear();

        assertThat(semanticSearch.findTripleCandidates(vector(1f, 0f), authorA, 10))
                .singleElement()
                .satisfies(candidate -> {
                    assertThat(candidate.subject()).isEqualTo("spring");
                    assertThat(candidate.chunkId()).isEqualTo(chunkA.getId());
                });
    }

    @Test
    void findsAndClaimsOnlySourcesWithoutRecentActivity() {
        Instant old = Instant.now().minus(2, ChronoUnit.HOURS);
        Instant cutoff = Instant.now().minus(1, ChronoUnit.HOURS);
        Source stalled = source(UUID.randomUUID(), "stalled");
        Source active = source(UUID.randomUUID(), "active");
        Source finished = source(UUID.randomUUID(), "finished");
        List.of(stalled, active, finished).forEach(sourceRepository::save);
        Chunk done = saveChunk(stalled, 0, ChunkProcessingStatus.COMPLETED, old);
        Chunk processing = saveChunk(stalled, 1, ChunkProcessingStatus.PROCESSING, old);
        Chunk pending = saveChunk(stalled, 2, ChunkProcessingStatus.PENDING, old);
        saveChunk(active, 0, ChunkProcessingStatus.COMPLETED, Instant.now());
        saveChunk(active, 1, ChunkProcessingStatus.PROCESSING, old);
        saveChunk(finished, 0, ChunkProcessingStatus.COMPLETED, old);
        saveChunk(finished, 1, ChunkProcessingStatus.FAILED, old);

        assertThat(chunkRepository.findStalledSourceIds(cutoff)).containsExactly(stalled.getId());
        assertThat(chunkRepository.findStalledChunkIds(active.getId(), cutoff)).isEmpty();
        assertThat(sourceRepository.findByIdForUpdate(stalled.getId())).isPresent();
        List<UUID> chunkIds = chunkRepository.findStalledChunkIds(stalled.getId(), cutoff);
        assertThat(chunkIds).containsExactly(processing.getId(), pending.getId());

        chunkRepository.claimUnfinished(List.of(done.getId(), processing.getId(), pending.getId()));

        assertThat(chunkRepository.findAllBySourceIdAndStatus(stalled.getId(), ChunkProcessingStatus.PROCESSING))
                .extracting(Chunk::getId).containsExactlyInAnyOrderElementsOf(chunkIds);
        assertThat(chunkRepository.findStalledSourceIds(cutoff)).isEmpty();
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void readsAndSavesChunksOutsideACallerTransaction() {
        Source source = source(UUID.randomUUID(), "async");
        sourceRepository.save(source);
        try {
            Chunk saved = chunkRepository.save(Chunk.create(source, "chunk", 0));

            assertThat(saved.getSource().getAuthorId()).isEqualTo(source.getAuthorId());
            assertThat(chunkRepository.findAllNotProcessedBySourceId(source.getId()))
                    .singleElement()
                    .satisfies(chunk -> assertThat(chunk.getSource().getTitle()).isEqualTo(source.getTitle()));
            assertThat(chunkRepository.findAllByIds(List.of(saved.getId()))).hasSize(1);
        } finally {
            jdbcTemplate.update("DELETE FROM sources WHERE id = ?", source.getId());
        }
    }

    @Test
    void keepsChunkOffsetsWhenTheChunkIsProcessed() {
        Source source = source(UUID.randomUUID(), "offsets");
        sourceRepository.save(source);
        chunkRepository.save(Chunk.create(source, new SourceSegment("trecho", 4, 10), 0));
        entityManager.flush();
        entityManager.clear();

        Chunk processed = chunkRepository.findAllBySourceId(source.getId()).getFirst();
        processed.markAsProcessed();
        chunkRepository.save(processed);
        entityManager.flush();
        entityManager.clear();

        assertThat(chunkRepository.findAllBySourceId(source.getId())).singleElement().satisfies(chunk -> {
            assertThat(chunk.isProcessed()).isTrue();
            assertThat(chunk.getStartOffset()).isEqualTo(4);
            assertThat(chunk.getEndOffset()).isEqualTo(10);
        });
    }

    @Test
    void persistsVersionedAnswerSnapshotWithoutLoadingCurrentKnowledgeRecords() {
        UUID userId = UUID.randomUUID();
        Question question = new Question(
                UUID.randomUUID(), userId, "How does retrieval work?", Instant.now().truncatedTo(ChronoUnit.MICROS));
        AnswerSnapshot snapshot = new AnswerSnapshot("hipporag-2",
                new AnswerSnapshot.RetrievalParameters(10, 30, 10, 20, 0.45, 0.85), List.of(), List.of(), List.of(), List.of(), "NO_CANDIDATES");
        Answer first = Answer.create(question.id(), snapshot);
        Answer second = Answer.create(question.id(), snapshot);

        historyRepository.saveQuestion(question);
        historyRepository.saveAnswer(first);
        historyRepository.saveAnswer(second);
        entityManager.flush();
        entityManager.clear();

        assertThat(historyRepository.findQuestionByIdAndUserId(question.id(), userId)).contains(question);
        assertThat(historyRepository.findAnswersByQuestionIdAndUserId(question.id(), userId))
                .extracting(Answer::snapshot)
                .containsExactly(snapshot, snapshot);
        assertThat(historyRepository.findAnswersByQuestionIdAndUserId(question.id(), UUID.randomUUID())).isEmpty();
    }

    private Chunk saveChunk(Source source, int index, ChunkProcessingStatus status, Instant updatedAt) {
        Chunk chunk = new Chunk(UUID.randomUUID(), source, "chunk " + index, index, status, null);
        chunkRepository.save(chunk);
        entityManager.flush();
        jdbcTemplate.update("UPDATE chunks SET updated_at = ? WHERE id = ?",
                Timestamp.from(updatedAt), chunk.getId());
        entityManager.clear();
        return chunk;
    }

    private Source source(UUID authorId, String suffix) {
        return new Source(UUID.randomUUID(), "source-" + suffix, "content-" + suffix, authorId);
    }

    private Chunk chunk(Source source, String content, float[] embedding) {
        return chunk(source, content, 0, embedding);
    }

    private Chunk chunk(Source source, String content, int index, float[] embedding) {
        return Chunk.create(UUID.randomUUID(), source, content, index, true, embedding);
    }

    private TripleExtracted triple(String subject, String predicate, String object, Chunk chunk, float[] embedding) {
        TripleExtracted triple = TripleExtracted.create(subject, predicate, object, chunk);
        triple.addEmbedding(embedding);
        return triple;
    }

    private float[] vector(float first, float second) {
        float[] vector = new float[384];
        vector[0] = first;
        vector[1] = second;
        return vector;
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @EntityScan(basePackages = "com.kairos.module.context_engine.infrastructure.relational.entity")
    @EnableJpaRepositories(basePackages = {
            "com.kairos.module.context_engine.infrastructure.relational.repository.chunk",
            "com.kairos.module.context_engine.infrastructure.relational.repository.source",
            "com.kairos.module.context_engine.infrastructure.relational.repository.triple",
            "com.kairos.module.context_engine.infrastructure.relational.repository.history"
    })
    static class IntegrationApplication {
    }
}
