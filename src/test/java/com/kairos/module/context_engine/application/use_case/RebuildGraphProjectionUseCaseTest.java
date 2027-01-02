package com.kairos.module.context_engine.application.use_case;

import com.kairos.module.context_engine.application.command.RebuildGraphProjectionCommand;
import com.kairos.module.context_engine.domain.model.projection.ChunkProjection;
import com.kairos.module.context_engine.domain.model.projection.ElementChanges;
import com.kairos.module.context_engine.domain.model.projection.ProjectionChanges;
import com.kairos.module.context_engine.domain.model.projection.RebuildReport;
import com.kairos.module.context_engine.domain.model.projection.RebuildScope;
import com.kairos.module.context_engine.domain.port.graph.GraphProjectionStore;
import com.kairos.module.context_engine.domain.port.repository.ProjectionSourceRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionOperations;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class RebuildGraphProjectionUseCaseTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final RebuildScope ALL = new RebuildScope.Everything();
    private static final ProjectionChanges ONE_PASSAGE = new ProjectionChanges(
            new ElementChanges(1, 0, 0), ElementChanges.NONE, ElementChanges.NONE, 0);

    @Mock private ProjectionSourceRepository sourceRepository;
    @Mock private GraphProjectionStore graphStore;
    @Mock private TransactionOperations transaction;

    private RebuildGraphProjectionUseCase useCase;

    @BeforeEach
    void setUp() {
        useCase = new RebuildGraphProjectionUseCase(sourceRepository, graphStore, transaction);
        when(transaction.execute(any())).thenAnswer(call ->
                call.<TransactionCallback<?>>getArgument(0).doInTransaction(null));
        when(sourceRepository.lockSource(any())).thenReturn(Optional.of(USER_ID));
        when(graphStore.reconcile(any(), anyBoolean())).thenReturn(ONE_PASSAGE);
        when(graphStore.findChunkIds(any(), anyString(), anyInt())).thenReturn(List.of());
    }

    @Test
    void reconcilesASourceInBatches() {
        UUID sourceId = sources(1).getFirst();
        when(sourceRepository.findChunks(sourceId, USER_ID, Integer.MIN_VALUE, 2)).thenReturn(List.of(chunk(0), chunk(1)));
        when(sourceRepository.findChunks(sourceId, USER_ID, 1, 2)).thenReturn(List.of(chunk(2)));

        RebuildReport report = run(new RebuildScope.OneSource(sourceId), false, null);

        assertThat(report.isComplete()).isTrue();
        assertThat(report.chunks()).isEqualTo(3);
        assertThat(report.changes().passages().created()).isEqualTo(2);
        verify(graphStore, times(2)).reconcile(any(), eq(false));
        verify(graphStore, never()).findChunkIds(any(), anyString(), anyInt());
    }

    @Test
    void rejectsAnUnknownSource() {
        assertThatThrownBy(() -> run(new RebuildScope.OneSource(UUID.randomUUID()), false, null))
                .isInstanceOf(IllegalArgumentException.class);
        verify(graphStore, never()).prepare();
    }

    @Test
    void skipsASourceBeingProcessed() {
        List<UUID> ids = sources(2);
        when(sourceRepository.hasUnfinishedChunks(ids.getFirst())).thenReturn(true);

        RebuildReport report = run(ALL, false, null);

        assertThat(report.busy()).isEqualTo(1);
        assertThat(report.reconciled()).isEqualTo(1);
        assertThat(report.isComplete()).isFalse();
        assertThat(report.aborted()).isFalse();
        verify(sourceRepository, never()).findChunks(eq(ids.getFirst()), any(), anyInt(), anyInt());
    }

    @Test
    void continuesAfterAnIsolatedFailure() {
        List<UUID> ids = sources(3);
        when(sourceRepository.lockSource(ids.get(1))).thenThrow(new IllegalStateException("broken"));

        RebuildReport report = run(ALL, false, null);

        assertThat(report.failed()).isEqualTo(1);
        assertThat(report.reconciled()).isEqualTo(2);
        assertThat(report.aborted()).isFalse();
        assertThat(report.isComplete()).isFalse();
    }

    @Test
    void stopsWhenFailuresAreConsecutiveAndTellsWhereToResume() {
        List<UUID> ids = sources(6);
        ids.subList(1, 6).forEach(id ->
                when(sourceRepository.lockSource(id)).thenThrow(new IllegalStateException("down")));

        RebuildReport report = run(ALL, false, null);

        assertThat(report.aborted()).isTrue();
        assertThat(report.failed()).isEqualTo(3);
        assertThat(report.resumeAfter()).isEqualTo(ids.getFirst());
        verify(sourceRepository, never()).lockSource(ids.get(4));
        verify(graphStore, never()).findChunkIds(any(), anyString(), anyInt());
    }

    @Test
    void resumesAfterTheGivenSource() {
        UUID resumeAfter = UUID.randomUUID();
        UUID next = UUID.randomUUID();
        when(sourceRepository.countSources(ALL, resumeAfter)).thenReturn(1L);
        when(sourceRepository.findSourceIds(eq(ALL), eq(resumeAfter), anyInt())).thenReturn(List.of(next));

        assertThat(run(ALL, false, resumeAfter).reconciled()).isEqualTo(1);
        verify(sourceRepository).lockSource(next);
    }

    @Test
    void removesOnlyChunksThatAreNotInPostgres() {
        sources(0);
        UUID existing = UUID.randomUUID();
        String obsolete = UUID.randomUUID().toString();
        when(graphStore.findChunkIds(USER_ID, "", 2)).thenReturn(List.of(existing.toString(), obsolete));
        when(graphStore.findChunkIds(USER_ID, obsolete, 2)).thenReturn(List.of("not-an-id"));
        when(sourceRepository.findExistingChunkIds(any())).thenReturn(Set.of(existing));
        when(graphStore.removeChunks(any(), anyBoolean())).thenReturn(ONE_PASSAGE);

        run(new RebuildScope.OneUser(USER_ID), false, null);

        verify(graphStore).removeChunks(List.of(obsolete), false);
        verify(graphStore).removeChunks(List.of("not-an-id"), false);
    }

    @Test
    void reportsAFailedCleanup() {
        UUID last = sources(1).getFirst();
        when(graphStore.findChunkIds(any(), anyString(), anyInt())).thenThrow(new IllegalStateException("down"));

        RebuildReport report = run(ALL, false, null);

        assertThat(report.aborted()).isTrue();
        assertThat(report.resumeAfter()).isEqualTo(last);
    }

    @Test
    void dryRunDoesNotPrepareTheGraph() {
        UUID sourceId = sources(1).getFirst();
        when(sourceRepository.findChunks(eq(sourceId), any(), anyInt(), anyInt())).thenReturn(List.of(chunk(0)));

        run(ALL, true, null);

        verify(graphStore, never()).prepare();
        verify(graphStore).reconcile(any(), eq(true));
    }

    private RebuildReport run(RebuildScope scope, boolean dryRun, UUID resumeAfter) {
        return useCase.execute(new RebuildGraphProjectionCommand(scope, dryRun, 2, resumeAfter));
    }

    private List<UUID> sources(int count) {
        List<UUID> ids = Stream.generate(UUID::randomUUID).limit(count).toList();
        when(sourceRepository.countSources(any(), any())).thenReturn((long) count);
        when(sourceRepository.findSourceIds(any(), any(), anyInt())).thenReturn(ids);
        return ids;
    }

    private static ChunkProjection chunk(int index) {
        return new ChunkProjection(UUID.randomUUID(), index, USER_ID, List.of(), 0);
    }
}
