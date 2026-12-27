package com.kairos.module.context_engine.application.use_case;

import com.kairos.module.context_engine.domain.model.knowledge.graph.ConceptGraph;
import com.kairos.module.context_engine.domain.model.knowledge.graph.GraphFilter;
import com.kairos.module.context_engine.domain.port.repository.KnowledgeReadRepository;
import com.kairos.share.security.context.RequestContextProvider;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
@RequiredArgsConstructor
public class GetConceptGraphUseCase {

    private final KnowledgeReadRepository knowledgeReadRepository;
    private final RequestContextProvider requestContextProvider;

    public ConceptGraph execute(GraphFilter filter) {
        UUID userId = requestContextProvider.getRequestContext().userId();
        return ConceptGraph.from(knowledgeReadRepository.findConceptLinks(userId), filter);
    }
}
