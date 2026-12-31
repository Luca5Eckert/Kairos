package com.kairos.module.context_engine.use_case;

import com.kairos.module.context_engine.application.use_case.RetryFailedChunksUseCase;
import com.kairos.module.context_engine.domain.event.RetrySourceContextEvent;
import com.kairos.module.context_engine.domain.model.content.Source;
import com.kairos.module.context_engine.domain.model.content.retry.DueChunk;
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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RetryFailedChunksUseCaseTest {

    private static final Instant NOW = Instant.parse("2026-12-30T12:00:00Z");

    @Mock SourceRepository sourceRepository;
    @Mock ChunkRepository chunkRepository;
    @Mock SourceEventPublisher eventPublisher;
    @InjectMocks RetryFailedChunksUseCase useCase;

    private final UUID sourceId = UUID.randomUUID();
    private final Source source = new Source(sourceId, "Source", "content", UUID.randomUUID());

    @Test
    void retry_publishesOnlyTheClaimedChunks() {
        UUID claimed = UUID.randomUUID();
        List<UUID> due = List.of(claimed, UUID.randomUUID());
        when(sourceRepository.findByIdForUpdate(sourceId)).thenReturn(Optional.of(source));
        when(chunkRepository.claimDueForRetry(due, NOW)).thenReturn(List.of(claimed));

        assertThat(useCase.retry(sourceId, due, NOW)).containsExactly(claimed);

        verify(eventPublisher).send(new RetrySourceContextEvent(sourceId, List.of(claimed)));
    }

    @Test
    void retry_publishesNothingWhenAnotherCallerClaimedTheChunks() {
        List<UUID> due = List.of(UUID.randomUUID());
        when(sourceRepository.findByIdForUpdate(sourceId)).thenReturn(Optional.of(source));
        when(chunkRepository.claimDueForRetry(due, NOW)).thenReturn(List.of());

        assertThat(useCase.retry(sourceId, due, NOW)).isEmpty();

        verifyNoInteractions(eventPublisher);
    }

    @Test
    void retry_ignoresDeletedSource() {
        when(sourceRepository.findByIdForUpdate(sourceId)).thenReturn(Optional.empty());

        assertThat(useCase.retry(sourceId, List.of(UUID.randomUUID()), NOW)).isEmpty();

        verifyNoInteractions(chunkRepository, eventPublisher);
    }

    @Test
    void findDue_countsTheRetriesInProgressAgainstTheLimit() {
        DueChunk due = new DueChunk(UUID.randomUUID(), sourceId);
        when(chunkRepository.countRetriesInProgress()).thenReturn(15L);
        when(chunkRepository.findDueForRetry(NOW, 5)).thenReturn(List.of(due));

        assertThat(useCase.findDue(NOW, 20)).containsExactly(due);
    }

    @Test
    void findDue_waitsWhenTheLimitIsReached() {
        when(chunkRepository.countRetriesInProgress()).thenReturn(21L);

        assertThat(useCase.findDue(NOW, 20)).isEmpty();

        verify(chunkRepository, never()).findDueForRetry(any(), anyInt());
    }
}
