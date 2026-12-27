-- Where each concept appears. Offsets are relative to the chunk content.
CREATE TABLE concept_mentions (
    id           UUID PRIMARY KEY,
    chunk_id     UUID    NOT NULL REFERENCES chunks (id) ON DELETE CASCADE,
    concept      TEXT    NOT NULL,
    start_offset INTEGER NOT NULL,
    end_offset   INTEGER NOT NULL,
    CONSTRAINT ck_concept_mentions_offsets CHECK (start_offset >= 0 AND end_offset > start_offset)
);

CREATE INDEX idx_concept_mentions_chunk_id ON concept_mentions (chunk_id);

-- Concepts that differ only in case are the same. Each user sees the spelling most used in their sources.
-- The C collation puts the uppercase spelling first on a tie, whatever the locale of the database.
CREATE VIEW concept_names AS
SELECT user_id,
       lower(name) AS concept_key,
       (mode() WITHIN GROUP (ORDER BY name COLLATE "C")) COLLATE "default" AS name
FROM (
    SELECT s.author_id AS user_id, btrim(written.name) AS name
    FROM triples t
    JOIN chunks c ON c.id = t.chunk_id
    JOIN sources s ON s.id = c.source_id
    CROSS JOIN LATERAL (VALUES (t.subject::TEXT), (t.object::TEXT)) AS written (name)
) spellings
WHERE name <> ''
GROUP BY user_id, lower(name);

CREATE OR REPLACE VIEW concept_links AS
SELECT s.author_id   AS user_id,
       s.id          AS source_id,
       s.title       AS source_title,
       c.id          AS chunk_id,
       c.chunk_index AS chunk_index,
       subject.name  AS subject,
       t.predicate   AS predicate,
       object.name   AS object
FROM triples t
JOIN chunks c ON c.id = t.chunk_id
JOIN sources s ON s.id = c.source_id
JOIN concept_names subject ON subject.user_id = s.author_id AND subject.concept_key = lower(btrim(t.subject))
JOIN concept_names object ON object.user_id = s.author_id AND object.concept_key = lower(btrim(t.object))
WHERE btrim(t.predicate) <> '';

CREATE OR REPLACE VIEW source_concepts AS
SELECT DISTINCT s.author_id AS user_id, s.id AS source_id, s.title AS source_title, n.name AS concept
FROM triples t
JOIN chunks c ON c.id = t.chunk_id
JOIN sources s ON s.id = c.source_id
CROSS JOIN LATERAL (VALUES (t.subject::TEXT), (t.object::TEXT)) AS written (name)
JOIN concept_names n ON n.user_id = s.author_id AND n.concept_key = lower(btrim(written.name));
