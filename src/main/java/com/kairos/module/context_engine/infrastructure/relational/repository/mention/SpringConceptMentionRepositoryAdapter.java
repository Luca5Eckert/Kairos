package com.kairos.module.context_engine.infrastructure.relational.repository.mention;

import com.kairos.module.context_engine.domain.model.content.mention.ConceptMention;
import com.kairos.module.context_engine.domain.port.repository.ConceptMentionRepository;
import com.kairos.module.context_engine.infrastructure.relational.entity.ConceptMentionEntity;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class SpringConceptMentionRepositoryAdapter implements ConceptMentionRepository {

    private final JpaConceptMentionRepository repository;

    @Override
    @Transactional
    public void replaceAll(UUID chunkId, List<ConceptMention> mentions) {
        repository.deleteByChunkId(chunkId);
        repository.saveAll(mentions.stream()
                .map(mention -> ConceptMentionEntity.of(chunkId, mention))
                .toList());
    }
}
