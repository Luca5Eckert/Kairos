package com.kairos.module.context_engine.application.use_case;

import com.kairos.module.context_engine.domain.model.knowledge.graph.ConceptCitation;
import com.kairos.module.context_engine.domain.model.knowledge.graph.ConceptDetails;
import com.kairos.module.context_engine.domain.port.repository.KnowledgeReadRepository;
import com.kairos.share.security.context.RequestContextProvider;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class GetConceptUseCase {

    private final KnowledgeReadRepository knowledgeReadRepository;
    private final RequestContextProvider requestContextProvider;

    public ConceptDetails execute(String name) {
        UUID userId = requestContextProvider.getRequestContext().userId();
        String concept = name.strip().toLowerCase(Locale.ROOT);

        List<ConceptCitation> citations = knowledgeReadRepository.findConceptCitations(userId, concept);
        if (citations.isEmpty()) {
            throw new EntityNotFoundException("Concept not found");
        }
        return ConceptDetails.from(concept, citations);
    }
}
