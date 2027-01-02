package com.kairos.module.context_engine.application.use_case;

import com.kairos.module.context_engine.application.command.RebuildGraphProjectionCommand;
import com.kairos.module.context_engine.application.use_case.GraphRebuildProgress.SourceResult;
import com.kairos.module.context_engine.domain.model.projection.ChunkProjection;
import com.kairos.module.context_engine.domain.model.projection.ProjectionChanges;
import com.kairos.module.context_engine.domain.model.projection.RebuildReport;
import com.kairos.module.context_engine.domain.model.projection.RebuildScope;
import com.kairos.module.context_engine.domain.port.graph.GraphProjectionStore;
import com.kairos.module.context_engine.domain.port.repository.ProjectionSourceRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.transaction.support.TransactionOperations;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Makes the Neo4j projection match PostgreSQL, which always wins.
 *
 * <p>Not a Spring component on purpose: only the administrative command creates it.
 */
@Slf4j
@RequiredArgsConstructor
public class RebuildGraphProjectionUseCase {

    private static final int SOURCE_PAGE_SIZE = 500;

    private final ProjectionSourceRepository sourceRepository;
    private final GraphProjectionStore graphStore;
    private final TransactionOperations transaction;

    public RebuildReport execute(RebuildGraphProjectionCommand command) {
        GraphRebuildProgress progress = new GraphRebuildProgress(
                command, sourceRepository.countSources(command.scope(), command.resumeAfter()));
        if (command.scope() instanceof RebuildScope.OneSource(UUID sourceId) && progress.total() == 0) {
            throw new IllegalArgumentException("Source not found: " + sourceId);
        }
        log.info("Starting graph rebuild scope={} dryRun={} sources={} batchSize={} resumeAfter={}",
                command.scope(), command.dryRun(), progress.total(), command.batchSize(), command.resumeAfter());

        if (!command.dryRun()) {
            graphStore.prepare();
        }
        reconcileSources(progress);
        if (!progress.aborted() && !(command.scope() instanceof RebuildScope.OneSource)) {
            removeObsoleteChunks(progress);
        }

        RebuildReport report = progress.report();
        log.info("Finished graph rebuild scope={} dryRun={} complete={} reconciled={} busy={} failed={} chunks={} "
                        + "invalidTriples={} changes={} durationMs={}{}",
                command.scope(), command.dryRun(), report.isComplete(), report.reconciled(), report.busy(),
                report.failed(), report.chunks(), report.invalidTriples(), report.changes(),
                report.duration().toMillis(),
                report.aborted() ? " aborted=true resumeAfter=" + report.resumeAfter() : "");
        return report;
    }

    private void reconcileSources(GraphRebuildProgress progress) {
        UUID after = progress.command().resumeAfter();
        List<UUID> page;
        do {
            page = sourceRepository.findSourceIds(progress.command().scope(), after, SOURCE_PAGE_SIZE);
            for (UUID sourceId : page) {
                reconcileSafely(sourceId, progress);
                if (progress.aborted()) {
                    return;
                }
                after = sourceId;
            }
        } while (page.size() == SOURCE_PAGE_SIZE);
    }

    private void reconcileSafely(UUID sourceId, GraphRebuildProgress progress) {
        long startedAt = System.nanoTime();
        progress.visit();
        try {
            SourceResult result = transaction.execute(status -> reconcile(sourceId, progress.command()));
            progress.add(sourceId, result);
            if (result.busy()) {
                log.warn("Skipped source {}/{} sourceId={}: its chunks are waiting for processing or being processed",
                        progress.visited(), progress.total(), sourceId);
            } else {
                log.info("Reconciled source {}/{} sourceId={} chunks={} invalidTriples={} changes={} durationMs={}",
                        progress.visited(), progress.total(), sourceId, result.chunks(), result.invalidTriples(),
                        result.changes(), millisSince(startedAt));
            }
        } catch (RuntimeException exception) {
            progress.fail();
            log.error("Failed to reconcile source {}/{} sourceId={} durationMs={}",
                    progress.visited(), progress.total(), sourceId, millisSince(startedAt), exception);
        }
    }

    /**
     * The lock is held until the graph is written. Chunks are claimed for a retry or a recovery with the same lock,
     * and a new source has unfinished chunks from the start, so no processing can begin in the meantime.
     */
    private SourceResult reconcile(UUID sourceId, RebuildGraphProjectionCommand command) {
        Optional<UUID> authorId = sourceRepository.lockSource(sourceId);
        if (authorId.isEmpty()) {
            return SourceResult.EMPTY;
        }
        if (sourceRepository.hasUnfinishedChunks(sourceId)) {
            return SourceResult.BUSY;
        }

        SourceResult result = SourceResult.EMPTY;
        int afterIndex = Integer.MIN_VALUE;
        List<ChunkProjection> batch;
        do {
            batch = sourceRepository.findChunks(sourceId, authorId.get(), afterIndex, command.batchSize());
            if (!batch.isEmpty()) {
                result = result.plus(batch, graphStore.reconcile(batch, command.dryRun()));
                afterIndex = batch.getLast().index();
            }
        } while (batch.size() == command.batchSize());
        return result;
    }

    /**
     * Removes what the graph holds for chunks that are not in PostgreSQL. A chunk is committed there before it
     * reaches the graph, so reading the graph first never takes a new chunk for an obsolete one.
     */
    private void removeObsoleteChunks(GraphRebuildProgress progress) {
        UUID userId = progress.command().scope() instanceof RebuildScope.OneUser(UUID id) ? id : null;
        int batchSize = progress.command().batchSize();
        try {
            String after = "";
            List<String> page;
            do {
                page = graphStore.findChunkIds(userId, after, batchSize);
                removeObsolete(page, progress);
                after = page.isEmpty() ? after : page.getLast();
            } while (page.size() == batchSize);
        } catch (RuntimeException exception) {
            progress.abort();
            log.error("Failed to remove obsolete chunks from the graph", exception);
        }
    }

    private void removeObsolete(List<String> chunkIds, GraphRebuildProgress progress) {
        List<String> obsolete = withoutExisting(chunkIds);
        if (obsolete.isEmpty()) {
            return;
        }
        ProjectionChanges changes = graphStore.removeChunks(obsolete, progress.command().dryRun());
        progress.add(changes);
        log.info("Obsolete chunks in the graph chunks={} changes={}", obsolete.size(), changes);
    }

    private List<String> withoutExisting(List<String> chunkIds) {
        Set<UUID> candidates = chunkIds.stream()
                .map(RebuildGraphProjectionUseCase::parse)
                .flatMap(Optional::stream)
                .collect(Collectors.toSet());
        Set<String> existing = candidates.isEmpty() ? Set.of()
                : sourceRepository.findExistingChunkIds(candidates).stream()
                        .map(UUID::toString)
                        .collect(Collectors.toSet());
        return chunkIds.stream().filter(chunkId -> !existing.contains(chunkId)).toList();
    }

    private static Optional<UUID> parse(String chunkId) {
        try {
            return Optional.of(UUID.fromString(chunkId));
        } catch (IllegalArgumentException exception) {
            return Optional.empty();
        }
    }

    private static long millisSince(long startedAt) {
        return Duration.ofNanos(System.nanoTime() - startedAt).toMillis();
    }
}
