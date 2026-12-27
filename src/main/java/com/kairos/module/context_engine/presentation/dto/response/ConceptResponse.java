package com.kairos.module.context_engine.presentation.dto.response;

import com.kairos.module.context_engine.domain.model.knowledge.graph.ConceptCitation;
import com.kairos.module.context_engine.domain.model.knowledge.graph.ConceptDetails;

import java.util.List;
import java.util.UUID;

public record ConceptResponse(
        String name,
        int sourceCount,
        List<RelationResponse> outgoing,
        int outgoingCount,
        List<RelationResponse> incoming,
        int incomingCount
) {

    public static ConceptResponse of(ConceptDetails concept) {
        return new ConceptResponse(
                concept.name(),
                concept.sourceCount(),
                concept.outgoing().stream().map(RelationResponse::of).toList(),
                concept.outgoingCount(),
                concept.incoming().stream().map(RelationResponse::of).toList(),
                concept.incomingCount()
        );
    }

    public record RelationResponse(String predicate, String concept, int sourceCount, CitationResponse citation) {
        static RelationResponse of(ConceptDetails.Relation relation) {
            return new RelationResponse(relation.predicate(), relation.concept(), relation.sourceCount(),
                    CitationResponse.of(relation.citation()));
        }
    }

    public record CitationResponse(UUID chunkId, String content, UUID sourceId, String sourceTitle) {
        static CitationResponse of(ConceptCitation citation) {
            return new CitationResponse(citation.chunkId(), citation.content(), citation.sourceId(),
                    citation.sourceTitle());
        }
    }
}
