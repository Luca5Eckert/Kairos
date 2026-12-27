package com.kairos.module.context_engine.application.use_case;

import com.kairos.module.context_engine.application.command.UploadSourceCommand;
import com.kairos.module.context_engine.domain.event.CreatedSourceEvent;
import com.kairos.module.context_engine.domain.model.content.Chunk;
import com.kairos.module.context_engine.domain.model.content.Source;
import com.kairos.module.context_engine.domain.port.event.SourceEventPublisher;
import com.kairos.module.context_engine.domain.port.repository.ChunkRepository;
import com.kairos.module.context_engine.domain.port.repository.SourceRepository;
import com.kairos.module.context_engine.domain.port.extraction.ChunkerExtractor;
import com.kairos.share.security.context.RequestContextProvider;
import com.kairos.share.limits.Limit;
import com.kairos.share.limits.LimitExceededException;
import com.kairos.share.limits.LimitsProperties;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

/**
 * Use case for uploading a source. It creates a new source, saves it to the repository,
 * and publishes a CreatedSourceEvent. Every limit is checked before anything is stored or published.
 */
@Component
public class UploadSourceUseCase {

    private final SourceRepository sourceRepository;
    private final ChunkRepository chunkRepository;

    private final SourceEventPublisher eventPublisher;

    private final ChunkerExtractor chunkerExtractor;
    private final RequestContextProvider requestContextProvider;
    private final LimitsProperties limits;

    public UploadSourceUseCase(SourceRepository sourceRepository, ChunkRepository chunkRepository, SourceEventPublisher eventPublisher, ChunkerExtractor chunkerExtractor, RequestContextProvider requestContextProvider, LimitsProperties limits) {
        this.sourceRepository = sourceRepository;
        this.chunkRepository = chunkRepository;
        this.eventPublisher = eventPublisher;
        this.chunkerExtractor = chunkerExtractor;
        this.requestContextProvider = requestContextProvider;
        this.limits = limits;
    }

    /**
     * Executes the upload source use case. It creates a new source based on the provided command,
     * @param command The command containing information to upload source.
     * @return The unique identifier of the newly created source.
     */
    @Transactional
    public UUID execute(UploadSourceCommand command) {
        LimitExceededException.check(Limit.TITLE, command.title().length(), limits.maxTitleLength());
        LimitExceededException.check(Limit.CONTENT, command.content().length(), limits.maxContentLength());

        UUID authorId = requestContextProvider.getRequestContext().userId();
        Optional<Source> existingSource = Optional
                .ofNullable(sourceRepository.findByAuthorIdAndTitleAndContent(authorId, command.title(), command.content()))
                .orElse(Optional.empty());
        if (existingSource.isPresent()) {
            return existingSource.get().getId();
        }

        LimitExceededException.check(
                Limit.SOURCES, sourceRepository.countByAuthorId(authorId) + 1, limits.maxSourcesPerUser());
        var chunks = chunkerExtractor.extract(command.content());
        LimitExceededException.check(Limit.CHUNKS, chunks.size(), limits.maxChunks());

        var source = Source.create(command.title(), command.content(), authorId);
        sourceRepository.save(source);

        for (int i = 0; i < chunks.size(); i++) {
            chunkRepository.save(Chunk.create(source, chunks.get(i), i));
        }

        var createdEvent = CreatedSourceEvent.of(source.getId());
        eventPublisher.send(createdEvent);

        return source.getId();
    }

}
