package com.kairos.module.context_engine.infrastructure.failure;

import com.google.genai.errors.ApiException;
import com.google.genai.errors.GenAiIOException;
import com.kairos.module.context_engine.domain.exception.EmbeddingException;
import com.kairos.module.context_engine.domain.model.content.retry.ChunkFailureCode;
import com.kairos.module.context_engine.domain.port.failure.ChunkFailureClassifier;
import org.neo4j.driver.exceptions.Neo4jException;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;

import java.sql.SQLException;
import java.util.Set;

/**
 * Classifies a failure by the exceptions of the clients in its cause chain, the deepest one first,
 * because Spring wraps failures of PostgreSQL and Neo4j in the same exceptions.
 */
@Component
public class ExceptionChunkFailureClassifier implements ChunkFailureClassifier {

    private static final int MAX_CAUSES = 20;

    /** Bad request and payload too large. Other client errors depend on quota or credentials, which can change. */
    private static final Set<Integer> REJECTED_STATUS = Set.of(400, 413);

    @Override
    public ChunkFailureCode classify(Throwable failure) {
        ChunkFailureCode code = ChunkFailureCode.UNEXPECTED;
        Throwable current = failure;
        for (int i = 0; current != null && i < MAX_CAUSES; i++, current = current.getCause()) {
            ChunkFailureCode found = classifyOne(current);
            if (found != ChunkFailureCode.UNEXPECTED) {
                code = found;
            }
        }
        return code;
    }

    private static ChunkFailureCode classifyOne(Throwable failure) {
        return switch (failure) {
            case ApiException api -> REJECTED_STATUS.contains(api.code())
                    ? ChunkFailureCode.LLM_REQUEST_REJECTED
                    : ChunkFailureCode.LLM_UNAVAILABLE;
            case GenAiIOException ignored -> ChunkFailureCode.LLM_UNAVAILABLE;
            case EmbeddingException ignored -> ChunkFailureCode.EMBEDDING_FAILURE;
            case Neo4jException ignored -> ChunkFailureCode.GRAPH_FAILURE;
            case SQLException ignored -> ChunkFailureCode.DATABASE_FAILURE;
            case DataAccessException ignored -> ChunkFailureCode.DATABASE_FAILURE;
            default -> ChunkFailureCode.UNEXPECTED;
        };
    }
}
