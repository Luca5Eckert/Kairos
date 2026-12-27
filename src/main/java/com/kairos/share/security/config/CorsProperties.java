package com.kairos.share.security.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.web.cors.CorsConfiguration;

import java.util.List;

/**
 * @param allowedOrigins origins of the web clients allowed to call the API; CORS is disabled when empty
 */
@ConfigurationProperties(prefix = "kairos.security.cors")
public record CorsProperties(List<String> allowedOrigins) {

    public CorsProperties {
        allowedOrigins = allowedOrigins == null ? List.of() : allowedOrigins.stream()
                .map(String::strip)
                .filter(origin -> !origin.isEmpty())
                .toList();
        if (allowedOrigins.contains(CorsConfiguration.ALL)) {
            throw new IllegalArgumentException("kairos.security.cors.allowed-origins must list each origin, not *");
        }
    }
}
