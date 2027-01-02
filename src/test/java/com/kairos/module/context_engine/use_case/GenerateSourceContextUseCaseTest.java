package com.kairos.module.context_engine.use_case;

import com.kairos.module.context_engine.application.command.GenerateSourceContextCommand;
import com.kairos.module.context_engine.application.use_case.GenerateSourceContextUseCase;
import com.kairos.module.context_engine.domain.model.Triple;
import com.kairos.module.context_engine.domain.model.content.Chunk;
import com.kairos.module.context_engine.domain.model.content.ChunkProcessingStatus;
import com.kairos.module.context_engine.domain.model.content.Source;
import com.kairos.module.context_engine.domain.model.content.retry.ChunkFailureCode;
import com.kairos.module.context_engine.domain.model.content.retry.ChunkRetryState;
import com.kairos.module.context_engine.domain.policy.ChunkRetryPolicy;
import com.kairos.module.context_engine.domain.port.embedding.EmbeddingProvider;
import com.kairos.module.context_engine.domain.port.failure.ChunkFailureClassifier;
import com.kairos.module.context_engine.domain.port.telemetry.ChunkRetryMetrics;
import com.kairos.module.context_engine.domain.port.extraction.TripleExtractor;
import com.kairos.module.context_engine.domain.port.graph.KnowledgeGraphStore;
import com.kairos.module.context_engine.domain.port.repository.ChunkRepository;
import com.kairos.module.context_engine.domain.port.repository.SourceRepository;
import com.kairos.module.context_engine.domain.port.repository.TripleRepository;
import com.kairos.module.context_engine.domain.model.content.mention.ConceptMention;
import com.kairos.module.context_engine.domain.port.repository.ConceptMentionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GenerateSourceContextUseCaseTest {

    private static final Instant NOW = Instant.parse("2026-12-30T12:00:00Z");

    @Mock TripleExtractor tripleExtractor;
    @Mock EmbeddingProvider embeddingProvider;
    @Mock KnowledgeGraphStore knowledgeGraphStore;
    @Mock ChunkRepository chunkRepository;
    @Mock SourceRepository sourceRepository;
    @Mock TripleRepository tripleRepository;
    @Mock ConceptMentionRepository conceptMentionRepository;
    @Mock ChunkFailureClassifier failureClassifier;
    @Mock ChunkRetryMetrics retryMetrics;

    private GenerateSourceContextUseCase useCase;

    private UUID sourceId;
    private UUID authorId;
    private Source source;

    @BeforeEach
    void setUp() {
        sourceId = UUID.randomUUID();
        authorId = UUID.randomUUID();
        source = new Source(sourceId, "Source", "content", authorId);
        ChunkRetryPolicy retryPolicy =
                new ChunkRetryPolicy(3, Duration.ofMinutes(1), 2, Duration.ofHours(1), 0, () -> 0);
        useCase = new GenerateSourceContextUseCase(tripleExtractor, knowledgeGraphStore, embeddingProvider,
                chunkRepository, sourceRepository, tripleRepository, conceptMentionRepository,
                failureClassifier, retryPolicy, retryMetrics, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private Chunk chunk(String content, int index) {
        return Chunk.create(UUID.randomUUID(), source, content, index, false, null);
    }

    @Test
    void execute_processesOnlyPendingChunksAndMarksThemCompleted() {
        Chunk chunk = chunk("chunk", 0);
        when(sourceRepository.findById(sourceId)).thenReturn(Optional.of(source));
        when(chunkRepository.findAllNotProcessedBySourceId(sourceId)).thenReturn(List.of(chunk));
        when(embeddingProvider.embed("chunk")).thenReturn(new float[]{0.1f});
        when(tripleExtractor.extract("chunk")).thenReturn(List.of());

        useCase.execute(GenerateSourceContextCommand.of(sourceId));

        assertThat(chunk.getProcessingStatus()).isEqualTo(ChunkProcessingStatus.COMPLETED);
        verify(knowledgeGraphStore).savePassages(anyList(), eq(authorId));
        verify(knowledgeGraphStore).saveAllForChunk(eq(chunk.getId()), eq(authorId), anyList());
    }

    @Test
    void execute_marksFailedChunkAndContinuesWithNextChunk() {
        Chunk failed = chunk("failed", 0);
        Chunk completed = chunk("completed", 1);
        when(sourceRepository.findById(sourceId)).thenReturn(Optional.of(source));
        when(chunkRepository.findAllNotProcessedBySourceId(sourceId)).thenReturn(List.of(failed, completed));
        when(embeddingProvider.embed("failed")).thenThrow(new RuntimeException("provider unavailable"));
        when(failureClassifier.classify(any())).thenReturn(ChunkFailureCode.EMBEDDING_FAILURE);
        when(embeddingProvider.embed("completed")).thenReturn(new float[]{0.2f});
        when(tripleExtractor.extract("completed")).thenReturn(List.of());

        useCase.execute(GenerateSourceContextCommand.of(sourceId));

        assertThat(failed.getProcessingStatus()).isEqualTo(ChunkProcessingStatus.FAILED);
        assertThat(failed.getRetryState())
                .isEqualTo(new ChunkRetryState(1, NOW, NOW.plusSeconds(60), ChunkFailureCode.EMBEDDING_FAILURE));
        verify(retryMetrics).retryScheduled(ChunkFailureCode.EMBEDDING_FAILURE);
        verify(retryMetrics, never()).retrySucceeded();
        assertThat(completed.getProcessingStatus()).isEqualTo(ChunkProcessingStatus.COMPLETED);
        verify(tripleExtractor, never()).extract("failed");
        verify(tripleExtractor).extract("completed");
    }

    @Test
    void executeClaimed_ignoresChunksOutsideSourceAndChunksNotProcessing() {
        Chunk claimed = new Chunk(UUID.randomUUID(), source, "claimed", 0,
                ChunkProcessingStatus.PROCESSING, null);
        Chunk pending = chunk("pending", 1);
        Source otherSource = new Source(UUID.randomUUID(), "Other", "content", authorId);
        Chunk other = new Chunk(UUID.randomUUID(), otherSource, "other", 0,
                ChunkProcessingStatus.PROCESSING, null);
        when(sourceRepository.findById(sourceId)).thenReturn(Optional.of(source));
        when(chunkRepository.findAllByIds(anyList())).thenReturn(List.of(claimed, pending, other));
        when(embeddingProvider.embed("claimed")).thenReturn(new float[]{0.1f});
        when(tripleExtractor.extract("claimed")).thenReturn(List.of(new Triple("outbox", "DEPENDS_ON", "relay")));
        when(embeddingProvider.embed("outbox depends on relay")).thenReturn(new float[]{0.2f});

        useCase.executeClaimed(sourceId, List.of(claimed.getId(), pending.getId(), other.getId()));

        assertThat(claimed.getProcessingStatus()).isEqualTo(ChunkProcessingStatus.COMPLETED);
        assertThat(pending.getProcessingStatus()).isEqualTo(ChunkProcessingStatus.PENDING);
        verify(embeddingProvider, never()).embed(contains(claimed.getId().toString()));
        verify(embeddingProvider, never()).embed("pending");
        verify(embeddingProvider, never()).embed("other");
    }

    @Test
    void execute_storesThePositionOfEachConcept() {
        Chunk chunk = chunk("O outbox garante a entrega", 0);
        when(sourceRepository.findById(sourceId)).thenReturn(Optional.of(source));
        when(chunkRepository.findAllNotProcessedBySourceId(sourceId)).thenReturn(List.of(chunk));
        when(embeddingProvider.embed(any())).thenReturn(new float[]{0.1f});
        when(tripleExtractor.extract(chunk.getContent())).thenReturn(List.of(
                new Triple("outbox", "garante", "entrega", 0.9, "outbox", "entrega")));

        useCase.execute(GenerateSourceContextCommand.of(sourceId));

        verify(conceptMentionRepository).replaceAll(chunk.getId(), List.of(
                new ConceptMention("outbox", 2, 8), new ConceptMention("entrega", 19, 26)));
        verify(tripleRepository).saveAll(argThat(triples -> triples.getFirst().getWeight() == 0.9));
    }

    @Test
    void execute_withNoPendingChunksDoesNoProcessingWork() {
        when(sourceRepository.findById(sourceId)).thenReturn(Optional.of(source));
        when(chunkRepository.findAllNotProcessedBySourceId(sourceId)).thenReturn(List.of());

        useCase.execute(GenerateSourceContextCommand.of(sourceId));

        verifyNoInteractions(embeddingProvider, tripleExtractor, knowledgeGraphStore, tripleRepository);
        verify(chunkRepository, never()).save(any());
    }

    @Test
    void executeClaimed_completesAChunkThatHadFailed() {
        Chunk chunk = failedBefore(1);
        givenClaimed(chunk);
        when(embeddingProvider.embed("chunk")).thenReturn(new float[]{0.1f});
        when(tripleExtractor.extract("chunk")).thenReturn(List.of());

        useCase.executeClaimed(sourceId, List.of(chunk.getId()));

        assertThat(chunk.getProcessingStatus()).isEqualTo(ChunkProcessingStatus.COMPLETED);
        assertThat(chunk.getRetryState().nextRetryAt()).isNull();
        verify(retryMetrics).retrySucceeded();
    }

    @Test
    void executeClaimed_stopsSchedulingAfterTheLastAttempt() {
        Chunk chunk = failedBefore(2);
        givenClaimed(chunk);
        when(embeddingProvider.embed("chunk")).thenThrow(new RuntimeException("provider unavailable"));
        when(failureClassifier.classify(any())).thenReturn(ChunkFailureCode.UNEXPECTED);

        useCase.executeClaimed(sourceId, List.of(chunk.getId()));

        assertThat(chunk.getProcessingStatus()).isEqualTo(ChunkProcessingStatus.FAILED);
        assertThat(chunk.getRetryState()).isEqualTo(new ChunkRetryState(3, NOW, null, ChunkFailureCode.UNEXPECTED));
        verify(retryMetrics).failedForGood(ChunkFailureCode.UNEXPECTED);
        verify(retryMetrics, never()).retryScheduled(any());
    }

    @Test
    void executeClaimed_doesNotScheduleAPermanentFailure() {
        Chunk chunk = failedBefore(0);
        givenClaimed(chunk);
        when(embeddingProvider.embed("chunk")).thenThrow(new RuntimeException("rejected"));
        when(failureClassifier.classify(any())).thenReturn(ChunkFailureCode.LLM_REQUEST_REJECTED);

        useCase.executeClaimed(sourceId, List.of(chunk.getId()));

        assertThat(chunk.getRetryState().nextRetryAt()).isNull();
        verify(retryMetrics).failedForGood(ChunkFailureCode.LLM_REQUEST_REJECTED);
    }

    @Test
    void executeClaimed_countsTheAttemptWhenTheResultCannotBeStored() {
        Chunk chunk = failedBefore(1);
        givenClaimed(chunk);
        when(embeddingProvider.embed("chunk")).thenReturn(new float[]{0.1f});
        when(tripleExtractor.extract("chunk")).thenReturn(List.of());
        when(chunkRepository.save(chunk))
                .thenReturn(chunk)
                .thenThrow(new IllegalStateException("database down"))
                .thenReturn(chunk);
        when(failureClassifier.classify(any())).thenReturn(ChunkFailureCode.DATABASE_FAILURE);

        useCase.executeClaimed(sourceId, List.of(chunk.getId()));

        assertThat(chunk.getProcessingStatus()).isEqualTo(ChunkProcessingStatus.FAILED);
        assertThat(chunk.getRetryState().failedAttempts()).isEqualTo(2);
        verify(retryMetrics, never()).retrySucceeded();
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void executeClaimed_logsTheFailureWithoutTheContent(CapturedOutput output) {
        Chunk chunk = failedBefore(0);
        givenClaimed(chunk);
        when(embeddingProvider.embed("chunk"))
                .thenThrow(new RuntimeException("cannot parse: private words", new IllegalStateException("private words")));
        when(failureClassifier.classify(any())).thenReturn(ChunkFailureCode.UNEXPECTED);

        useCase.executeClaimed(sourceId, List.of(chunk.getId()));

        assertThat(output)
                .contains("sourceId=" + sourceId, "chunkId=" + chunk.getId(), "attempt=1",
                        "nextRetryAt=" + NOW.plusSeconds(60), "java.lang.IllegalStateException")
                .doesNotContain("private words");
    }

    private Chunk failedBefore(int failedAttempts) {
        return new Chunk(UUID.randomUUID(), source, "chunk", 0, ChunkProcessingStatus.PROCESSING, null, null, null,
                new ChunkRetryState(failedAttempts, null, null, null));
    }

    private void givenClaimed(Chunk chunk) {
        when(sourceRepository.findById(sourceId)).thenReturn(Optional.of(source));
        when(chunkRepository.findAllByIds(List.of(chunk.getId()))).thenReturn(List.of(chunk));
    }
}
