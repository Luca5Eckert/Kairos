package com.kairos.share.limits;

import com.kairos.share.exception.ErrorResponse;
import com.kairos.share.exception.GlobalHandlerException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;

class LimitExceededResponseTest {

    private final GlobalHandlerException handler = new GlobalHandlerException();

    @ParameterizedTest
    @CsvSource({"BODY,413", "CONTENT,413", "TITLE,400", "QUESTION,400", "CHUNKS,422", "SOURCES,422"})
    void answersEachLimitWithItsStatus(Limit limit, int status) {
        ResponseEntity<ErrorResponse> response = handler.handle(
                new LimitExceededException(limit, 10), new MockHttpServletRequest("POST", "/sources"));

        assertThat(response.getStatusCode().value()).isEqualTo(status);
        assertThat(response.getBody().code()).isEqualTo(status);
        assertThat(response.getBody().description()).contains("10");
    }

    @Test
    void usesSafeDefaults() {
        LimitsProperties limits = new LimitsProperties(null, 0, 0, 0, 0);

        assertThat(limits.maxBodySize().toBytes()).isEqualTo(1_048_576);
        assertThat(limits.maxTitleLength()).isEqualTo(200);
        assertThat(limits.maxContentLength()).isEqualTo(200_000);
        assertThat(limits.maxChunks()).isEqualTo(300);
        assertThat(limits.maxSourcesPerUser()).isEqualTo(1_000);
    }
}
