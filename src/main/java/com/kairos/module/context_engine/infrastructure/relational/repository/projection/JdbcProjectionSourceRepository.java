package com.kairos.module.context_engine.infrastructure.relational.repository.projection;

import com.kairos.module.context_engine.domain.model.knowledge.Concept;
import com.kairos.module.context_engine.domain.model.projection.ChunkProjection;
import com.kairos.module.context_engine.domain.model.projection.ProjectedTriple;
import com.kairos.module.context_engine.domain.model.projection.RebuildScope;
import com.kairos.module.context_engine.domain.port.repository.ProjectionSourceRepository;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Uses JDBC because the entities would also load the texts and the embeddings, which the graph does not need.
 */
public class JdbcProjectionSourceRepository implements ProjectionSourceRepository {

    /** Comes before every other UUID in PostgreSQL. */
    private static final UUID FIRST = new UUID(0, 0);

    private final NamedParameterJdbcTemplate jdbc;

    public JdbcProjectionSourceRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public long countSources(RebuildScope scope, UUID after) {
        Long count = jdbc.queryForObject("SELECT count(*) FROM sources WHERE id > :after" + condition(scope),
                parameters(scope, after), Long.class);
        return count == null ? 0 : count;
    }

    @Override
    public List<UUID> findSourceIds(RebuildScope scope, UUID after, int limit) {
        return jdbc.query(
                "SELECT id FROM sources WHERE id > :after" + condition(scope) + " ORDER BY id LIMIT :limit",
                parameters(scope, after).addValue("limit", limit),
                (row, number) -> row.getObject("id", UUID.class));
    }

    @Override
    public Optional<UUID> lockSource(UUID sourceId) {
        return jdbc.query("SELECT author_id FROM sources WHERE id = :sourceId FOR NO KEY UPDATE",
                new MapSqlParameterSource("sourceId", sourceId),
                (row, number) -> row.getObject("author_id", UUID.class)).stream().findFirst();
    }

    @Override
    public boolean hasUnfinishedChunks(UUID sourceId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (
                    SELECT 1 FROM chunks
                    WHERE source_id = :sourceId AND processing_status IN ('PENDING', 'PROCESSING')
                )
                """, new MapSqlParameterSource("sourceId", sourceId), Boolean.class));
    }

    @Override
    public List<ChunkProjection> findChunks(UUID sourceId, UUID authorId, int afterIndex, int limit) {
        record IndexedChunk(UUID id, int index) {
        }
        List<IndexedChunk> chunks = jdbc.query("""
                SELECT id, chunk_index FROM chunks
                WHERE source_id = :sourceId AND chunk_index > :afterIndex
                ORDER BY chunk_index
                LIMIT :limit
                """,
                new MapSqlParameterSource("sourceId", sourceId)
                        .addValue("afterIndex", afterIndex)
                        .addValue("limit", limit),
                (row, number) -> new IndexedChunk(row.getObject("id", UUID.class), row.getInt("chunk_index")));
        if (chunks.isEmpty()) {
            return List.of();
        }

        Map<UUID, List<ProjectedTriple>> triples = new HashMap<>();
        Map<UUID, Integer> invalid = new HashMap<>();
        jdbc.query("""
                SELECT chunk_id, subject, predicate, object, weight FROM triples
                WHERE chunk_id IN (:chunkIds)
                ORDER BY key
                """,
                new MapSqlParameterSource("chunkIds", chunks.stream().map(IndexedChunk::id).toList()),
                row -> {
                    UUID chunkId = row.getObject("chunk_id", UUID.class);
                    String subject = row.getString("subject");
                    String predicate = row.getString("predicate");
                    String object = row.getString("object");
                    if (isBlank(subject) || predicate == null || isBlank(object)) {
                        invalid.merge(chunkId, 1, Integer::sum);
                        return;
                    }
                    triples.computeIfAbsent(chunkId, id -> new ArrayList<>()).add(new ProjectedTriple(
                            Concept.create(subject), predicate, Concept.create(object),
                            row.getObject("weight", Double.class)));
                });

        return chunks.stream()
                .map(chunk -> new ChunkProjection(chunk.id(), chunk.index(), authorId,
                        triples.getOrDefault(chunk.id(), List.of()), invalid.getOrDefault(chunk.id(), 0)))
                .toList();
    }

    @Override
    public Set<UUID> findExistingChunkIds(Collection<UUID> chunkIds) {
        return new HashSet<>(jdbc.query("SELECT id FROM chunks WHERE id IN (:chunkIds)",
                new MapSqlParameterSource("chunkIds", chunkIds),
                (row, number) -> row.getObject("id", UUID.class)));
    }

    private static String condition(RebuildScope scope) {
        return switch (scope) {
            case RebuildScope.OneSource source -> " AND id = :scopeId";
            case RebuildScope.OneUser user -> " AND author_id = :scopeId";
            case RebuildScope.Everything everything -> "";
        };
    }

    private static MapSqlParameterSource parameters(RebuildScope scope, UUID after) {
        MapSqlParameterSource parameters = new MapSqlParameterSource("after", after == null ? FIRST : after);
        return switch (scope) {
            case RebuildScope.OneSource(UUID sourceId) -> parameters.addValue("scopeId", sourceId);
            case RebuildScope.OneUser(UUID userId) -> parameters.addValue("scopeId", userId);
            case RebuildScope.Everything everything -> parameters;
        };
    }

    private static boolean isBlank(String text) {
        return text == null || text.isBlank();
    }
}
