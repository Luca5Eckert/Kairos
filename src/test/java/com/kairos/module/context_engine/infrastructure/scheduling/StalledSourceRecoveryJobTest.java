package com.kairos.module.context_engine.infrastructure.scheduling;

import com.kairos.module.context_engine.application.use_case.RecoverStalledSourcesUseCase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class StalledSourceRecoveryJobTest {

    private static final Instant NOW = Instant.parse("2026-12-24T12:00:00Z");
    private static final Instant CUTOFF = Instant.parse("2026-12-24T11:30:00Z");

    @Mock RecoverStalledSourcesUseCase useCase;

    private StalledSourceRecoveryJob job;

    @BeforeEach
    void setUp() {
        job = new StalledSourceRecoveryJob(useCase, Clock.fixed(NOW, ZoneOffset.UTC), 1_800_000);
    }

    @Test
    void recoversEverySourceEvenWhenOneFails() {
        UUID failing = UUID.randomUUID();
        UUID healthy = UUID.randomUUID();
        when(useCase.findStalled(CUTOFF)).thenReturn(List.of(failing, healthy));
        when(useCase.recover(failing, CUTOFF)).thenThrow(new IllegalStateException("database error"));
        when(useCase.recover(healthy, CUTOFF)).thenReturn(1);

        assertThatCode(job::recoverStalledSources).doesNotThrowAnyException();

        verify(useCase).recover(healthy, CUTOFF);
    }

    @Test
    void survivesFailureWhileLookingForSources() {
        when(useCase.findStalled(CUTOFF)).thenThrow(new IllegalStateException("database down"));

        assertThatCode(job::recoverStalledSources).doesNotThrowAnyException();
    }
}
