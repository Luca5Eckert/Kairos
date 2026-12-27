package com.kairos.module.context_engine.domain.model.retrieval.source;

/** How a search was executed. */
public enum RetrievalMode {
    /** The graph ranked the chunks. */
    GRAPH,
    /** The graph found nothing, so the chunks come from the vector search. */
    GRAPH_EMPTY,
    /** The graph could not be used, so the chunks come from the vector search. */
    GRAPH_UNAVAILABLE,
    /** Nothing in the sources was close enough to the question to start a search. */
    NO_CANDIDATES
}
