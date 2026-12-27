package com.kairos.module.context_engine.domain.port.graph;

/** The knowledge graph could not answer because of an operational failure. */
public class KnowledgeGraphUnavailableException extends RuntimeException {

    public KnowledgeGraphUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
