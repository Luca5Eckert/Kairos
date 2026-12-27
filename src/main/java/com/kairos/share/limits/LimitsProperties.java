package com.kairos.share.limits;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;

/**
 * @param maxBodySize       largest HTTP body, in bytes
 * @param maxTitleLength    longest title of a source, in characters
 * @param maxContentLength  longest content of a source, in characters
 * @param maxChunks         largest number of chunks of a source; each one is a call to the language model
 * @param maxSourcesPerUser largest number of sources of a user
 */
@ConfigurationProperties(prefix = "kairos.limits")
public record LimitsProperties(
        DataSize maxBodySize,
        int maxTitleLength,
        int maxContentLength,
        int maxChunks,
        int maxSourcesPerUser
) {
    public LimitsProperties {
        maxBodySize = maxBodySize != null && maxBodySize.toBytes() > 0 ? maxBodySize : DataSize.ofMegabytes(1);
        maxTitleLength = maxTitleLength > 0 ? maxTitleLength : 200;
        maxContentLength = maxContentLength > 0 ? maxContentLength : 200_000;
        maxChunks = maxChunks > 0 ? maxChunks : 300;
        maxSourcesPerUser = maxSourcesPerUser > 0 ? maxSourcesPerUser : 1_000;
    }
}
