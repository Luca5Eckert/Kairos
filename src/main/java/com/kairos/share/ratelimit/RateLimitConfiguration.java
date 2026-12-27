package com.kairos.share.ratelimit;

import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.HandlerExceptionResolver;

@Configuration
@EnableConfigurationProperties(RateLimitProperties.class)
public class RateLimitConfiguration {

    @Bean
    public RateLimiter rateLimiter() {
        return new InMemoryRateLimiter(System::nanoTime);
    }

    /** Runs after the security filters, because most limits depend on the authenticated user. */
    @Bean
    @ConditionalOnProperty(name = "kairos.rate-limit.enabled", havingValue = "true", matchIfMissing = true)
    public RateLimitFilter rateLimitFilter(
            RateLimitProperties properties,
            RateLimiter rateLimiter,
            MeterRegistry meterRegistry,
            @Qualifier("handlerExceptionResolver") HandlerExceptionResolver exceptionResolver
    ) {
        return new RateLimitFilter(properties, rateLimiter, meterRegistry, exceptionResolver);
    }
}
