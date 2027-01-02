package com.kairos.module.context_engine.infrastructure.graph.projection;

import java.util.List;

/** What the graph holds now for some chunks. The {@code elementId} identifies each node and relationship. */
record GraphState(List<PassageState> passages, List<ContainsState> contains, List<TripleState> triples) {

    record PassageState(String elementId, String chunkId, String userId) {
    }

    record ContainsState(String elementId, String passageElementId, String chunkId, String concept, String userId,
                         Double weight) {
    }

    record TripleState(String elementId, String chunkId, String subject, String predicate, String object,
                       String userId, String subjectName, String objectName, Double weight) {
    }
}
