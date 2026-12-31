package com.kairos.module.context_engine.infrastructure.failure;

import com.google.genai.errors.ApiException;
import com.google.genai.errors.GenAiIOException;
import com.kairos.module.context_engine.domain.exception.EmbeddingException;
import com.kairos.module.context_engine.domain.model.content.retry.ChunkFailureCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.neo4j.driver.exceptions.ServiceUnavailableException;
import org.springframework.dao.DataAccessResourceFailureException;

import java.sql.SQLException;

import static org.assertj.core.api.Assertions.assertThat;

class ExceptionChunkFailureClassifierTest {

    private final ExceptionChunkFailureClassifier classifier = new ExceptionChunkFailureClassifier();

    @ParameterizedTest
    @CsvSource({
            "400, LLM_REQUEST_REJECTED", "413, LLM_REQUEST_REJECTED",
            "401, LLM_UNAVAILABLE", "403, LLM_UNAVAILABLE", "429, LLM_UNAVAILABLE", "503, LLM_UNAVAILABLE"
    })
    void classifiesGeminiFailuresByStatus(int status, ChunkFailureCode expected) {
        var failure = new RuntimeException("Failed to generate content", new ApiException(status, "STATUS", "message"));

        assertThat(classifier.classify(failure)).isEqualTo(expected);
    }

    @Test
    void tellsNeo4jAndPostgresApartInsideSpringExceptions() {
        assertThat(classifier.classify(new DataAccessResourceFailureException("down",
                new ServiceUnavailableException("down")))).isEqualTo(ChunkFailureCode.GRAPH_FAILURE);
        assertThat(classifier.classify(new DataAccessResourceFailureException("down",
                new SQLException("down")))).isEqualTo(ChunkFailureCode.DATABASE_FAILURE);
        assertThat(classifier.classify(new DataAccessResourceFailureException("down")))
                .isEqualTo(ChunkFailureCode.DATABASE_FAILURE);
    }

    @Test
    void classifiesTheOtherFailuresAsTransient() {
        assertThat(classifier.classify(new GenAiIOException("timeout"))).isEqualTo(ChunkFailureCode.LLM_UNAVAILABLE);
        assertThat(classifier.classify(new EmbeddingException("onnx"))).isEqualTo(ChunkFailureCode.EMBEDDING_FAILURE);
        assertThat(classifier.classify(new IllegalStateException("?"))).isEqualTo(ChunkFailureCode.UNEXPECTED);
        assertThat(ChunkFailureCode.UNEXPECTED.isPermanent()).isFalse();
    }
}
