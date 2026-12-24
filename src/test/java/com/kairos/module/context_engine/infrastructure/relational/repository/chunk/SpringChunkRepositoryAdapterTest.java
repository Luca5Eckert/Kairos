package com.kairos.module.context_engine.infrastructure.relational.repository.chunk;

import com.kairos.module.context_engine.domain.model.content.Chunk;
import com.kairos.module.context_engine.domain.model.content.Source;
import com.kairos.module.context_engine.domain.model.content.ChunkProcessingStatus;
import com.kairos.module.context_engine.infrastructure.relational.entity.ChunkEntity;
import com.kairos.module.context_engine.infrastructure.relational.entity.SourceEntity;
import com.kairos.module.context_engine.infrastructure.relational.repository.chunk.JpaChunkRepository;
import com.kairos.module.context_engine.infrastructure.relational.repository.chunk.SpringChunkRepositoryAdapter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SpringChunkRepositoryAdapterTest {

    @Mock
    private JpaChunkRepository jpaChunkRepository;

    private SpringChunkRepositoryAdapter adapter;

    @BeforeEach
    void setUp() {
        adapter = new SpringChunkRepositoryAdapter(jpaChunkRepository);
    }

    @Test
    @DisplayName("findAllBySourceId - delegates to the Spring Data source id query")
    void findAllBySourceId_delegatesToJpaRepository() {
        UUID sourceId = UUID.randomUUID();
        when(jpaChunkRepository.findAllBySource_Id(sourceId)).thenReturn(List.of());

        adapter.findAllBySourceId(sourceId);

        verify(jpaChunkRepository).findAllBySource_Id(sourceId);
    }

    @Test
    @DisplayName("findAllBySourceId - maps entities back to domain chunks")
    void findAllBySourceId_mapsEntitiesToDomainChunks() {
        UUID sourceId = UUID.randomUUID();
        SourceEntity source = new SourceEntity(sourceId, "Title", "Source content");
        ChunkEntity entity = new ChunkEntity(
                UUID.randomUUID(),
                source,
                "chunk content",
                3,
                ChunkProcessingStatus.COMPLETED,
                new float[]{0.1f, 0.2f}
        );

        when(jpaChunkRepository.findAllBySource_Id(sourceId)).thenReturn(List.of(entity));

        List<Chunk> result = adapter.findAllBySourceId(sourceId);

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().getSource().getId()).isEqualTo(sourceId);
        assertThat(result.getFirst().getContent()).isEqualTo("chunk content");
        assertThat(result.getFirst().getIndex()).isEqualTo(3);
        assertThat(result.getFirst().isProcessed()).isTrue();
        assertThat(result.getFirst().getEmbedding()).containsExactly(0.1f, 0.2f);
    }

    @Test
    @DisplayName("save - persists a domain chunk and returns the saved entity as domain")
    void save_mapsDomainToEntityAndBack() {
        Source source = new Source(UUID.randomUUID(), "Title", "Source content");
        Chunk chunk = Chunk.create(UUID.randomUUID(), source, "chunk content", 0, false, new float[]{0.3f});
        ChunkEntity savedEntity = new ChunkEntity(
                chunk.getId(),
                SourceEntity.of(source),
                chunk.getContent(),
                chunk.getIndex(),
                chunk.getProcessingStatus(),
                chunk.getEmbedding()
        );

        when(jpaChunkRepository.save(any(ChunkEntity.class))).thenReturn(savedEntity);

        Chunk result = adapter.save(chunk);

        assertThat(result.getId()).isEqualTo(chunk.getId());
        assertThat(result.getSource().getId()).isEqualTo(source.getId());
        assertThat(result.getContent()).isEqualTo("chunk content");
        assertThat(result.getEmbedding()).containsExactly(0.3f);
    }

    @Test
    @DisplayName("stalled lookups and claims only consider unfinished chunks")
    void stalledOperations_useUnfinishedStatuses() {
        UUID sourceId = UUID.randomUUID();
        UUID chunkId = UUID.randomUUID();
        Instant cutoff = Instant.parse("2026-12-24T12:00:00Z");
        Set<ChunkProcessingStatus> unfinished =
                Set.of(ChunkProcessingStatus.PENDING, ChunkProcessingStatus.PROCESSING);
        when(jpaChunkRepository.findStalledSourceIds(unfinished, cutoff)).thenReturn(List.of(sourceId));
        when(jpaChunkRepository.findStalledChunkIds(sourceId, unfinished, cutoff)).thenReturn(List.of(chunkId));

        assertThat(adapter.findStalledSourceIds(cutoff)).containsExactly(sourceId);
        assertThat(adapter.findStalledChunkIds(sourceId, cutoff)).containsExactly(chunkId);
        adapter.claimUnfinished(List.of(chunkId));

        verify(jpaChunkRepository).updateStatus(
                eq(List.of(chunkId)), eq(unfinished), eq(ChunkProcessingStatus.PROCESSING), any(Instant.class));
    }
}
