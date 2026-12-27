package com.kairos.share.limits;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.HandlerExceptionResolver;

@Configuration
@EnableConfigurationProperties(LimitsProperties.class)
public class LimitsConfiguration {

    /** Runs after the security filters, so the response keeps the CORS headers. */
    @Bean
    public BodySizeLimitFilter bodySizeLimitFilter(
            LimitsProperties properties,
            @Qualifier("handlerExceptionResolver") HandlerExceptionResolver exceptionResolver
    ) {
        return new BodySizeLimitFilter(properties.maxBodySize().toBytes(), exceptionResolver);
    }
}
