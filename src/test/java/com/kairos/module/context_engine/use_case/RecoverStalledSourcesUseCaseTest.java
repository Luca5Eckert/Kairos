package com.kairos.module.context_engine.use_case;

import com.kairos.module.context_engine.application.use_case.RecoverStalledSourcesUseCase;
import com.kairos.module.context_engine.domain.event.RetrySourceContextEvent;
import com.kairos.module.context_engine.domain.model.content.Source;
import com.kairos.module.context_engine.domain.port.event.SourceEventPublisher;
import com.kairos.module.context_engine.domain.port.repository.ChunkRepository;
import com.kairos.module.context_engine.domain.port.repository.SourceRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RecoverStalledSourcesUseCaseTest {

    private static final Instant CUTOFF = Instant.parse("2026-12-24T12:00:00Z");

    @Mock SourceRepository sourceRepository;
    @Mock ChunkRepository chunkRepository;
    @Mock SourceEventPublisher eventPublisher;
    @InjectMocks RecoverStalledSourcesUseCase useCase;

    private final UUID sourceId = UUID.randomUUID();
    private final Source source = new Source(sourceId, "Source", "content", UUID.randomUUID());

    @Test
    void recover_claimsStalledChunksAndPublishesThem() {
        List<UUID> chunkIds = List.of(UUID.randomUUID(), UUID.randomUUID());
        when(sourceRepository.findByIdForUpdate(sourceId)).thenReturn(Optional.of(source));
        when(chunkRepository.findStalledChunkIds(sourceId, CUTOFF)).thenReturn(chunkIds);

        assertThat(useCase.recover(sourceId, CUTOFF)).isEqualTo(2);

        verify(chunkRepository).claimUnfinished(chunkIds);
        verify(eventPublisher).send(new RetrySourceContextEvent(sourceId, chunkIds));
    }

    @Test
    void recover_doesNothingWhenTheSourceBecameActiveAgain() {
        when(sourceRepository.findByIdForUpdate(sourceId)).thenReturn(Optional.of(source));
        when(chunkRepository.findStalledChunkIds(sourceId, CUTOFF)).thenReturn(List.of());

        assertThat(useCase.recover(sourceId, CUTOFF)).isZero();

        verify(chunkRepository, never()).claimUnfinished(anyList());
        verifyNoInteractions(eventPublisher);
    }

    @Test
    void recover_ignoresDeletedSource() {
        when(sourceRepository.findByIdForUpdate(sourceId)).thenReturn(Optional.empty());

        assertThat(useCase.recover(sourceId, CUTOFF)).isZero();

        verifyNoInteractions(chunkRepository, eventPublisher);
    }

    @Test
    void findStalled_returnsStalledSources() {
        when(chunkRepository.findStalledSourceIds(CUTOFF)).thenReturn(List.of(sourceId));

        assertThat(useCase.findStalled(CUTOFF)).containsExactly(sourceId);
    }
}
