package com.kairos.module.context_engine.domain.model.content.retry;

/**
 * Why a chunk failed. Safe to store, log and use as a metric label: it never carries content.
 */
public enum ChunkFailureCode {
    /** The language model refused the request itself, so sending it again gives the same result. */
    LLM_REQUEST_REJECTED(true),
    LLM_UNAVAILABLE(false),
    EMBEDDING_FAILURE(false),
    GRAPH_FAILURE(false),
    DATABASE_FAILURE(false),
    UNEXPECTED(false);

    private final boolean permanent;

    ChunkFailureCode(boolean permanent) {
        this.permanent = permanent;
    }

    public boolean isPermanent() {
        return permanent;
    }
}
