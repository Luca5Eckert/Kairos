package com.kairos.module.context_engine.domain.policy;

import com.kairos.module.context_engine.domain.model.content.retry.ChunkFailureCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ChunkRetryPolicyTest {

    private static final Instant NOW = Instant.parse("2026-12-30T12:00:00Z");
    private static final Duration MINUTE = Duration.ofMinutes(1);
    private static final Duration HOUR = Duration.ofHours(1);

    @ParameterizedTest
    @CsvSource({"1, 1", "2, 4", "3, 16", "4, 60", "9, 60"})
    void growsTheDelayUpToTheLimit(int failedAttempts, int minutes) {
        assertThat(policy(10, 0, 0).nextRetryAt(failedAttempts, ChunkFailureCode.LLM_UNAVAILABLE, NOW))
                .contains(NOW.plus(Duration.ofMinutes(minutes)));
    }

    @Test
    void jitterOnlyShortensTheDelay() {
        assertThat(policy(5, 0.5, 0).nextRetryAt(1, ChunkFailureCode.GRAPH_FAILURE, NOW))
                .contains(NOW.plusSeconds(60));
        assertThat(policy(5, 0.5, 1).nextRetryAt(1, ChunkFailureCode.GRAPH_FAILURE, NOW))
                .contains(NOW.plusSeconds(30));
    }

    @Test
    void stopsAtTheLastAttempt() {
        assertThat(policy(3, 0, 0).nextRetryAt(2, ChunkFailureCode.UNEXPECTED, NOW)).isPresent();
        assertThat(policy(3, 0, 0).nextRetryAt(3, ChunkFailureCode.UNEXPECTED, NOW)).isEmpty();
    }

    @Test
    void neverRetriesPermanentFailures() {
        assertThat(policy(5, 0, 0).nextRetryAt(1, ChunkFailureCode.LLM_REQUEST_REJECTED, NOW)).isEmpty();
    }

    @Test
    void rejectsInvalidSettings() {
        assertThatThrownBy(() -> new ChunkRetryPolicy(0, MINUTE, 2, HOUR, 0, () -> 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ChunkRetryPolicy(3, Duration.ZERO, 2, HOUR, 0, () -> 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ChunkRetryPolicy(3, HOUR, 2, MINUTE, 0, () -> 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ChunkRetryPolicy(3, MINUTE, 0.5, HOUR, 0, () -> 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ChunkRetryPolicy(3, MINUTE, 2, HOUR, 1.1, () -> 0))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static ChunkRetryPolicy policy(int maxAttempts, double jitter, double random) {
        return new ChunkRetryPolicy(maxAttempts, MINUTE, 4, HOUR, jitter, () -> random);
    }
}
