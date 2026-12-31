package com.kairos.module.context_engine.integration;

import com.kairos.module.context_engine.application.use_case.GenerateSourceContextUseCase;
import com.kairos.module.context_engine.application.use_case.RetryFailedChunksUseCase;
import com.kairos.module.context_engine.application.use_case.RetrySourceContextUseCase;
import com.kairos.module.context_engine.domain.event.RetrySourceContextEvent;
import com.kairos.module.context_engine.domain.exception.SourceRetryConflictException;
import com.kairos.module.context_engine.domain.model.content.Chunk;
import com.kairos.module.context_engine.domain.model.content.ChunkProcessingStatus;
import com.kairos.module.context_engine.domain.model.content.Source;
import com.kairos.module.context_engine.domain.model.content.retry.ChunkFailureCode;
import com.kairos.module.context_engine.domain.model.content.retry.ChunkRetryState;
import com.kairos.module.context_engine.domain.model.content.retry.DueChunk;
import com.kairos.module.context_engine.domain.policy.ChunkRetryPolicy;
import com.kairos.module.context_engine.domain.port.embedding.EmbeddingProvider;
import com.kairos.module.context_engine.domain.port.event.SourceEventPublisher;
import com.kairos.module.context_engine.domain.port.extraction.TripleExtractor;
import com.kairos.module.context_engine.domain.port.graph.KnowledgeGraphStore;
import com.kairos.module.context_engine.domain.port.repository.ConceptMentionRepository;
import com.kairos.module.context_engine.domain.port.repository.TripleRepository;
import com.kairos.module.context_engine.domain.port.telemetry.ChunkRetryMetrics;
import com.kairos.module.context_engine.infrastructure.failure.ExceptionChunkFailureClassifier;
import com.kairos.module.context_engine.infrastructure.relational.repository.chunk.SpringChunkRepositoryAdapter;
import com.kairos.module.context_engine.infrastructure.relational.repository.source.SpringSourceRepositoryAdapter;
import com.kairos.share.security.context.RequestContext;
import com.kairos.share.security.context.RequestContextProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Every step commits, so each read sees only what a restarted application would find in the database. */
@SpringBootTest(
        classes = PostgresPersistenceIntegrationTest.IntegrationApplication.class,
        properties = "spring.jpa.hibernate.ddl-auto=validate"
)
@Import({
        SpringSourceRepositoryAdapter.class,
        SpringChunkRepositoryAdapter.class,
        RetryFailedChunksUseCase.class,
        RetrySourceContextUseCase.class
})
@Testcontainers(disabledWithoutDocker = true)
class AutomaticChunkRetryIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-12-30T12:00:00Z");

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("pgvector/pgvector:pg16")
            .withDatabaseName("kairos")
            .withUsername("kairos")
            .withPassword("kairos");

    @Autowired private SpringSourceRepositoryAdapter sourceRepository;
    @Autowired private SpringChunkRepositoryAdapter chunkRepository;
    @Autowired private RetryFailedChunksUseCase retryFailedChunks;
    @Autowired private RetrySourceContextUseCase manualRetry;
    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired private JdbcTemplate jdbcTemplate;

    @MockitoBean private SourceEventPublisher eventPublisher;
    @MockitoBean private RequestContextProvider requestContextProvider;

    private final EmbeddingProvider embeddingProvider = mock(EmbeddingProvider.class);

    private ExecutorService threads;
    private Source source;
    private int nextIndex;

    @DynamicPropertySource
    static void postgresProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @BeforeEach
    void setUp() {
        threads = Executors.newFixedThreadPool(2);
        source = new Source(UUID.randomUUID(), "source", "content", UUID.randomUUID());
        sourceRepository.save(source);
        when(requestContextProvider.getRequestContext())
                .thenReturn(new RequestContext(source.getAuthorId(), "user@example.com", List.of()));
    }

    @AfterEach
    void tearDown() {
        threads.shutdownNow();
        jdbcTemplate.update("DELETE FROM sources");
    }

    @Test
    void selectsOnlyFailedChunksThatAreDue() {
        ChunkRetryState due = retryAt(NOW);
        Chunk second = save(ChunkProcessingStatus.FAILED, due);
        Chunk first = save(ChunkProcessingStatus.FAILED, retryAt(NOW.minusSeconds(60)));
        List<Chunk> others = List.of(
                save(ChunkProcessingStatus.FAILED, retryAt(NOW.plusSeconds(1))),
                save(ChunkProcessingStatus.FAILED, retryAt(null)),
                save(ChunkProcessingStatus.COMPLETED, due),
                save(ChunkProcessingStatus.PENDING, due),
                save(ChunkProcessingStatus.PROCESSING, due));

        assertThat(retryFailedChunks.countDue(NOW)).isEqualTo(2);
        assertThat(retryFailedChunks.findDue(NOW, 20)).containsExactly(
                new DueChunk(first.getId(), source.getId()), new DueChunk(second.getId(), source.getId()));
        assertThat(retryFailedChunks.findDue(NOW, 2)).extracting(DueChunk::chunkId).containsExactly(first.getId());
        assertThat(retryFailedChunks.retry(source.getId(), others.stream().map(Chunk::getId).toList(), NOW)).isEmpty();
        verify(eventPublisher, times(0)).send(any(RetrySourceContextEvent.class));
    }

    @Test
    void retriesUntilTheChunkIsCompleted() {
        Chunk chunk = save(ChunkProcessingStatus.PROCESSING, ChunkRetryState.NONE);
        when(embeddingProvider.embed(any())).thenThrow(new IllegalStateException("down")).thenReturn(new float[384]);

        process(chunk, NOW);

        assertThat(reload(chunk).getRetryState())
                .isEqualTo(new ChunkRetryState(1, NOW, NOW.plusSeconds(60), ChunkFailureCode.UNEXPECTED));
        assertThat(retryFailedChunks.findDue(NOW.plusSeconds(59), 20)).isEmpty();

        Instant later = NOW.plusSeconds(60);
        assertThat(claimDue(later)).containsExactly(chunk.getId());
        process(chunk, later);

        assertThat(reload(chunk).getProcessingStatus()).isEqualTo(ChunkProcessingStatus.COMPLETED);
        assertThat(claimDue(NOW.plus(Duration.ofDays(1)))).isEmpty();
    }

    @Test
    void keepsTheChunkFailedAfterTheLastAttempt() {
        Chunk chunk = save(ChunkProcessingStatus.PROCESSING, ChunkRetryState.NONE);
        when(embeddingProvider.embed(any())).thenThrow(new IllegalStateException("down"));

        process(chunk, NOW);
        assertThat(claimDue(NOW.plusSeconds(60))).containsExactly(chunk.getId());
        process(chunk, NOW.plusSeconds(60));

        Chunk exhausted = reload(chunk);
        assertThat(exhausted.getProcessingStatus()).isEqualTo(ChunkProcessingStatus.FAILED);
        assertThat(exhausted.getRetryState().failedAttempts()).isEqualTo(2);
        assertThat(claimDue(NOW.plus(Duration.ofDays(1)))).isEmpty();
        assertThat(sourceRepository.findAllSourcesProgressByAuthorId(source.getAuthorId()))
                .singleElement().satisfies(progress -> assertThat(progress.failedChunks()).isEqualTo(1));

        manualRetry.execute(source.getId());

        assertThat(reload(chunk).getProcessingStatus()).isEqualTo(ChunkProcessingStatus.PROCESSING);
        assertThat(reload(chunk).getRetryState()).isEqualTo(ChunkRetryState.NONE);
    }

    @Test
    void doesNotClaimAChunkThatAnotherTransactionIsClaiming() {
        List<UUID> chunkIds = List.of(save(ChunkProcessingStatus.FAILED, retryAt(NOW)).getId());

        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            assertThat(chunkRepository.claimDueForRetry(chunkIds, NOW)).isEqualTo(chunkIds);
            Future<List<UUID>> other = threads.submit(() -> claimInNewTransaction(chunkIds));
            assertThat(get(other)).isEmpty();
        });

        assertThat(claimInNewTransaction(chunkIds)).isEmpty();
    }

    @Test
    void twoInstancesNeverRetryTheSameChunk() throws Exception {
        for (int round = 0; round < 10; round++) {
            List<UUID> chunkIds = new ArrayList<>();
            for (int i = 0; i < 5; i++) {
                chunkIds.add(save(ChunkProcessingStatus.FAILED, retryAt(NOW)).getId());
            }
            Callable<List<UUID>> instance = () -> retryFailedChunks.retry(source.getId(), chunkIds, NOW);

            List<UUID> claimed = new ArrayList<>();
            atTheSameTime(instance, instance).forEach(claimed::addAll);

            assertThat(claimed).containsExactlyInAnyOrderElementsOf(chunkIds);
        }
    }

    @Test
    void manualAndAutomaticRetriesNeverTakeTheSameChunk() throws Exception {
        int rounds = 10;
        for (int round = 0; round < rounds; round++) {
            Chunk chunk = save(ChunkProcessingStatus.FAILED, retryAt(NOW));
            Callable<Boolean> automatic =
                    () -> !retryFailedChunks.retry(source.getId(), List.of(chunk.getId()), NOW).isEmpty();
            Callable<Boolean> manual = () -> {
                try {
                    manualRetry.execute(source.getId());
                    return true;
                } catch (SourceRetryConflictException conflict) {
                    return false;
                }
            };

            assertThat(atTheSameTime(automatic, manual)).containsExactlyInAnyOrder(true, false);
            jdbcTemplate.update("DELETE FROM chunks");
        }
        verify(eventPublisher, times(rounds)).send(any(RetrySourceContextEvent.class));
    }

    @Test
    void manualRetryConflictsWithAnAutomaticOneInProgress() {
        save(ChunkProcessingStatus.FAILED, retryAt(NOW));
        claimDue(NOW);

        assertThatThrownBy(() -> manualRetry.execute(source.getId())).isInstanceOf(SourceRetryConflictException.class);
    }

    private List<UUID> claimInNewTransaction(List<UUID> chunkIds) {
        return new TransactionTemplate(transactionManager)
                .execute(status -> chunkRepository.claimDueForRetry(chunkIds, NOW));
    }

    private List<UUID> claimDue(Instant now) {
        List<UUID> chunkIds = retryFailedChunks.findDue(now, 20).stream().map(DueChunk::chunkId).toList();
        return chunkIds.isEmpty() ? List.of() : retryFailedChunks.retry(source.getId(), chunkIds, now);
    }

    private void process(Chunk chunk, Instant now) {
        new GenerateSourceContextUseCase(
                mock(TripleExtractor.class), mock(KnowledgeGraphStore.class), embeddingProvider,
                chunkRepository, sourceRepository, mock(TripleRepository.class), mock(ConceptMentionRepository.class),
                new ExceptionChunkFailureClassifier(),
                new ChunkRetryPolicy(2, Duration.ofMinutes(1), 2, Duration.ofHours(1), 0, () -> 0),
                mock(ChunkRetryMetrics.class), Clock.fixed(now, ZoneOffset.UTC)
        ).executeClaimed(source.getId(), List.of(chunk.getId()));
    }

    private Chunk save(ChunkProcessingStatus status, ChunkRetryState retryState) {
        return chunkRepository.save(
                new Chunk(UUID.randomUUID(), source, "chunk", nextIndex++, status, null, null, null, retryState));
    }

    private static ChunkRetryState retryAt(Instant nextRetryAt) {
        return new ChunkRetryState(1, NOW.minusSeconds(120), nextRetryAt, ChunkFailureCode.LLM_UNAVAILABLE);
    }

    private Chunk reload(Chunk chunk) {
        return chunkRepository.findAllByIds(List.of(chunk.getId())).getFirst();
    }

    private <T> List<T> atTheSameTime(Callable<T> first, Callable<T> second) {
        CyclicBarrier barrier = new CyclicBarrier(2);
        List<Future<T>> results = List.of(first, second).stream()
                .map(action -> threads.submit(() -> {
                    barrier.await(10, TimeUnit.SECONDS);
                    return action.call();
                }))
                .toList();
        return results.stream().map(AutomaticChunkRetryIntegrationTest::get).toList();
    }

    private static <T> T get(Future<T> result) {
        try {
            return result.get(30, TimeUnit.SECONDS);
        } catch (Exception exception) {
            throw new AssertionError(exception);
        }
    }
}
