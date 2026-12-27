package com.kairos.module.context_engine.presentation.dto.response;

import com.kairos.module.context_engine.domain.model.knowledge.graph.ConceptGraph;

import java.util.List;

public record ConceptGraphResponse(
        List<NodeResponse> nodes,
        List<EdgeResponse> edges,
        int totalConcepts,
        boolean truncated
) {

    public static ConceptGraphResponse of(ConceptGraph graph) {
        return new ConceptGraphResponse(
                graph.nodes().stream()
                        .map(node -> new NodeResponse(node.concept(), node.degree(), node.sourceCount()))
                        .toList(),
                graph.edges().stream()
                        .map(edge -> new EdgeResponse(
                                edge.subject(), edge.predicate(), edge.object(), edge.sourceCount()))
                        .toList(),
                graph.totalConcepts(),
                graph.truncated()
        );
    }

    public record NodeResponse(String concept, int degree, int sourceCount) {
    }

    public record EdgeResponse(String subject, String predicate, String object, int sourceCount) {
    }
}
