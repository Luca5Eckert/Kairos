package com.kairos.share.ratelimit;

import com.kairos.share.exception.GlobalHandlerException;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.servlet.HandlerExceptionResolver;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class RateLimitFilterTest {

    private static final RateLimitPolicy ONE = new RateLimitPolicy(1, Duration.ofMinutes(1));

    @Mock private HandlerExceptionResolver exceptionResolver;

    private final SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();
    private RateLimitFilter filter;

    @BeforeEach
    void setUp() {
        filter = new RateLimitFilter(new RateLimitProperties(true, ONE, ONE, ONE, ONE),
                new InMemoryRateLimiter(() -> 0), meterRegistry, exceptionResolver);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void rejectsTheSecondLoginOfTheSameAddressAndIgnoresAForgedHeader() throws Exception {
        assertThat(accepts("POST", "/auth/login", "10.0.0.1")).isTrue();
        assertThat(accepts("POST", "/auth/login", "10.0.0.1")).isFalse();
        assertThat(accepts("POST", "/auth/login", "10.0.0.2")).isTrue();

        verify(exceptionResolver).resolveException(any(), any(), isNull(), any(RateLimitExceededException.class));
        assertThat(meterRegistry.get("kairos.rate.limit.rejected").tags("policy", "auth", "endpoint", "/auth/**")
                .counter().count()).isEqualTo(1);
    }

    @Test
    void countsEachUserAndEachPolicySeparately() throws Exception {
        authenticate("first");
        assertThat(accepts("POST", "/sources/search", "10.0.0.1")).isTrue();
        assertThat(accepts("POST", "/sources/search", "10.0.0.1")).isFalse();
        assertThat(accepts("POST", "/sources", "10.0.0.1")).isTrue();
        assertThat(accepts("POST", "/sources/1/retry", "10.0.0.1")).isFalse();
        assertThat(accepts("GET", "/sources/progress", "10.0.0.1")).isTrue();

        authenticate("second");
        assertThat(accepts("POST", "/sources/search", "10.0.0.1")).isTrue();
    }

    @Test
    void doesNotLimitPublicRoutesOutsideAuthentication() throws Exception {
        assertThat(accepts("GET", "/actuator/health", "10.0.0.1")).isTrue();
        assertThat(accepts("GET", "/actuator/health", "10.0.0.1")).isTrue();
    }

    @Test
    void answers429WithTheSecondsToWait() {
        var response = new GlobalHandlerException().handle(
                new RateLimitExceededException(Duration.ofMillis(1_200)), new MockHttpServletRequest("POST", "/sources"));

        assertThat(response.getStatusCode().value()).isEqualTo(429);
        assertThat(response.getHeaders().getFirst("Retry-After")).isEqualTo("2");
    }

    private boolean accepts(String method, String path, String address) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest(method, path);
        request.setServletPath(path);
        request.setRemoteAddr(address);
        request.addHeader("X-Forwarded-For", UUID.randomUUID().toString());
        MockFilterChain chain = new MockFilterChain();
        filter.doFilter(request, new MockHttpServletResponse(), chain);
        return chain.getRequest() != null;
    }

    private static void authenticate(String user) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(user, null, List.of()));
    }
}
