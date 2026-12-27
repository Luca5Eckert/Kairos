package com.kairos.share.ratelimit;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/**
 * @param auth   login, registration and email confirmation, by IP address
 * @param upload new sources and retries, by user
 * @param search searches, by user
 * @param read   every other route, by user
 */
@ConfigurationProperties(prefix = "kairos.rate-limit")
public record RateLimitProperties(
        @DefaultValue("true") boolean enabled,
        RateLimitPolicy auth,
        RateLimitPolicy upload,
        RateLimitPolicy search,
        RateLimitPolicy read
) {
    public RateLimitProperties {
        auth = auth != null ? auth : new RateLimitPolicy(10, Duration.ofMinutes(1));
        upload = upload != null ? upload : new RateLimitPolicy(60, Duration.ofHours(1));
        search = search != null ? search : new RateLimitPolicy(20, Duration.ofMinutes(1));
        read = read != null ? read : new RateLimitPolicy(300, Duration.ofMinutes(1));
    }
}
