package com.kairos.module.context_engine.use_case;

import com.kairos.module.context_engine.application.use_case.GetConceptUseCase;
import com.kairos.module.context_engine.application.use_case.GetSourceUseCase;
import com.kairos.module.context_engine.application.use_case.GetSuggestionsUseCase;
import com.kairos.module.context_engine.domain.model.content.Chunk;
import com.kairos.module.context_engine.domain.model.content.ChunkProcessingStatus;
import com.kairos.module.context_engine.domain.model.content.Source;
import com.kairos.module.context_engine.domain.model.content.reading.ChunkRelation;
import com.kairos.module.context_engine.domain.model.content.reading.SourceDetails;
import com.kairos.module.context_engine.domain.model.progress.SourceProcessingStatus;
import com.kairos.module.context_engine.domain.model.suggestion.Suggestions;
import com.kairos.module.context_engine.domain.port.repository.ChunkRepository;
import com.kairos.module.context_engine.domain.port.repository.KnowledgeReadRepository;
import com.kairos.module.context_engine.domain.port.repository.SourceRepository;
import com.kairos.share.security.context.RequestContext;
import com.kairos.share.security.context.RequestContextProvider;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class KnowledgeReadUseCaseTest {

    @Mock private KnowledgeReadRepository knowledgeReadRepository;
    @Mock private SourceRepository sourceRepository;
    @Mock private ChunkRepository chunkRepository;
    @Mock private RequestContextProvider requestContextProvider;

    private final UUID userId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        lenient().when(requestContextProvider.getRequestContext())
                .thenReturn(new RequestContext(userId, "a@example.com", List.of()));
    }

    @Test
    void readsASourceThatIsStillBeingProcessed() {
        Source source = new Source(UUID.randomUUID(), "Notes", "First. Second.", userId);
        Chunk ready = new Chunk(UUID.randomUUID(), source, "First.", 0, ChunkProcessingStatus.COMPLETED, null);
        Chunk waiting = new Chunk(UUID.randomUUID(), source, "Second.", 1, ChunkProcessingStatus.PROCESSING, null);
        ChunkRelation relation = new ChunkRelation(ready.getId(), "a", "USES", "b");
        when(sourceRepository.findByIdAndAuthorId(source.getId(), userId)).thenReturn(Optional.of(source));
        when(chunkRepository.findAllBySourceId(source.getId())).thenReturn(List.of(waiting, ready));
        when(knowledgeReadRepository.findRelationsBySourceId(userId, source.getId())).thenReturn(List.of(relation));

        SourceDetails details = sourceUseCase().execute(source.getId());

        assertThat(details.progress().status()).isEqualTo(SourceProcessingStatus.PROCESSING);
        assertThat(details.chunks()).containsExactly(ready, waiting);
        assertThat(details.relationsOf(ready)).containsExactly(relation);
        assertThat(details.relationsOf(waiting)).isEmpty();
    }

    @Test
    void doesNotReadTheSourceOfAnotherUser() {
        UUID sourceId = UUID.randomUUID();
        when(sourceRepository.findByIdAndAuthorId(sourceId, userId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> sourceUseCase().execute(sourceId)).isInstanceOf(EntityNotFoundException.class);
        verifyNoInteractions(chunkRepository, knowledgeReadRepository);
    }

    @Test
    void doesNotFindAConceptThatTheUserDoesNotHave() {
        when(knowledgeReadRepository.findConceptCitations(userId, "kafka")).thenReturn(List.of());

        assertThatThrownBy(() -> new GetConceptUseCase(knowledgeReadRepository, requestContextProvider).execute(" Kafka "))
                .isInstanceOf(EntityNotFoundException.class);
    }

    @Test
    void suggestsOnlyAfterTheSecondCharacter() {
        Suggestions found = new Suggestions(List.of(), List.of(new Suggestions.ConceptSuggestion("kafka", 1)), List.of());
        when(knowledgeReadRepository.findSuggestions(userId, "ka", 5)).thenReturn(found);
        GetSuggestionsUseCase useCase = new GetSuggestionsUseCase(knowledgeReadRepository, requestContextProvider);

        assertThat(useCase.execute(" k ")).isEqualTo(Suggestions.empty());
        assertThat(useCase.execute("")).isEqualTo(Suggestions.empty());
        assertThat(useCase.execute(" ka ")).isEqualTo(found);
    }

    private GetSourceUseCase sourceUseCase() {
        return new GetSourceUseCase(sourceRepository, chunkRepository, knowledgeReadRepository, requestContextProvider);
    }
}
