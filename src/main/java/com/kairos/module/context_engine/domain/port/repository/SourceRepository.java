package com.kairos.module.context_engine.domain.port.repository;

import com.kairos.module.context_engine.domain.model.content.Source;
import com.kairos.module.context_engine.domain.model.progress.SourceProgressUpload;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SourceRepository {

    /**
     * Save a source to the repository.
     * @param source The source to be saved.
     */
    void save(Source source);

    /**
     * Find a source by its unique identifier.
     * @param id The unique identifier of the source to be retrieved.
     * @return An Optional containing the source if found, or empty if not found.
     */
    Optional<Source> findById(UUID id);

    Optional<Source> findByIdAndAuthorId(UUID id, UUID authorId);

    /** Locks the source until the current transaction ends. */
    Optional<Source> findByIdForUpdate(UUID id);

    Optional<Source> findByIdAndAuthorIdForUpdate(UUID id, UUID authorId);

    Optional<Source> findByAuthorIdAndTitleAndContent(UUID authorId, String title, String content);

    /**
     * Retrieve a list of sources from the repository, limited to a specified number.
     * @param k The maximum number of sources to retrieve.
     * @return A list of sources retrieved from the repository, limited to the specified number.
     */
    List<Source> findAll(int k);

    /**
     * Retrieve a list of source progress for a specific author, newest first. The source content is not loaded.
     * @param authorId The unique identifier of the author.
     * @return A list of source progress for the specified author.
     */
    List<SourceProgressUpload> findAllSourcesProgressByAuthorId(UUID authorId);

    long countByAuthorId(UUID authorId);
}
