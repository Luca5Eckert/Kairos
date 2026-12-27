package com.kairos.module.context_engine.application.use_case;

import com.kairos.module.context_engine.domain.model.content.Source;
import com.kairos.module.context_engine.domain.model.content.reading.SourceDetails;
import com.kairos.module.context_engine.domain.port.repository.ChunkRepository;
import com.kairos.module.context_engine.domain.port.repository.KnowledgeReadRepository;
import com.kairos.module.context_engine.domain.port.repository.SourceRepository;
import com.kairos.share.security.context.RequestContextProvider;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
@RequiredArgsConstructor
public class GetSourceUseCase {

    private static final int RELATED_SOURCE_LIMIT = 20;

    private final SourceRepository sourceRepository;
    private final ChunkRepository chunkRepository;
    private final KnowledgeReadRepository knowledgeReadRepository;
    private final RequestContextProvider requestContextProvider;

    /** Returns the source with what is ready so far, even while it is being processed. */
    public SourceDetails execute(UUID sourceId) {
        UUID userId = requestContextProvider.getRequestContext().userId();
        Source source = sourceRepository.findByIdAndAuthorId(sourceId, userId)
                .orElseThrow(() -> new EntityNotFoundException("Source not found"));

        return SourceDetails.from(
                source,
                chunkRepository.findAllBySourceId(sourceId),
                knowledgeReadRepository.findRelationsBySourceId(userId, sourceId),
                knowledgeReadRepository.findMentionsBySourceId(userId, sourceId),
                knowledgeReadRepository.findRelatedSources(userId, sourceId, RELATED_SOURCE_LIMIT)
        );
    }
}
