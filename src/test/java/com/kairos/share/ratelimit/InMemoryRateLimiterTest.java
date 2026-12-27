package com.kairos.share.ratelimit;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;

class InMemoryRateLimiterTest {

    private static final RateLimitPolicy TWO_PER_MINUTE = new RateLimitPolicy(2, Duration.ofMinutes(1));

    private final AtomicLong now = new AtomicLong();
    private final InMemoryRateLimiter limiter = new InMemoryRateLimiter(now::get);

    @Test
    void acceptsABurstAndTellsHowLongToWait() {
        assertThat(limiter.tryAcquire("user", TWO_PER_MINUTE)).isZero();
        assertThat(limiter.tryAcquire("user", TWO_PER_MINUTE)).isZero();
        assertThat(limiter.tryAcquire("user", TWO_PER_MINUTE)).isEqualTo(Duration.ofSeconds(30));
    }

    @Test
    void recoversOneRequestAtATimeUpToTheCapacity() {
        exhaust("user");

        advance(Duration.ofSeconds(30));
        assertThat(limiter.tryAcquire("user", TWO_PER_MINUTE)).isZero();
        assertThat(limiter.tryAcquire("user", TWO_PER_MINUTE)).isPositive();

        advance(Duration.ofHours(1));
        exhaust("user");
        assertThat(limiter.tryAcquire("user", TWO_PER_MINUTE)).isPositive();
    }

    @Test
    void countsEachUserSeparately() {
        exhaust("first");

        assertThat(limiter.tryAcquire("second", TWO_PER_MINUTE)).isZero();
    }

    @Test
    void forgetsWhoHasNoRecentRequests() {
        exhaust("first");
        advance(Duration.ofMinutes(2));

        limiter.tryAcquire("second", TWO_PER_MINUTE);

        assertThat(limiter.size()).isEqualTo(1);
    }

    @Test
    void neverAcceptsMoreThanTheCapacityAtTheSameTime() throws Exception {
        RateLimitPolicy policy = new RateLimitPolicy(10, Duration.ofMinutes(1));
        List<Callable<Duration>> requests = Collections.nCopies(100, () -> limiter.tryAcquire("user", policy));

        int accepted = 0;
        try (ExecutorService executor = Executors.newFixedThreadPool(8)) {
            for (Future<Duration> request : executor.invokeAll(requests)) {
                accepted += request.get().isZero() ? 1 : 0;
            }
        }

        assertThat(accepted).isEqualTo(10);
    }

    private void exhaust(String key) {
        limiter.tryAcquire(key, TWO_PER_MINUTE);
        limiter.tryAcquire(key, TWO_PER_MINUTE);
    }

    private void advance(Duration duration) {
        now.addAndGet(duration.toNanos());
    }
}
