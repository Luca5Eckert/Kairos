CREATE EXTENSION IF NOT EXISTS unaccent;

-- Relations between concepts, with the source and the user they belong to.
CREATE VIEW concept_links AS
SELECT s.author_id             AS user_id,
       s.id                    AS source_id,
       s.title                 AS source_title,
       c.id                    AS chunk_id,
       c.chunk_index           AS chunk_index,
       lower(btrim(t.subject)) AS subject,
       t.predicate             AS predicate,
       lower(btrim(t.object))  AS object
FROM triples t
JOIN chunks c ON c.id = t.chunk_id
JOIN sources s ON s.id = c.source_id
WHERE btrim(t.subject) <> ''
  AND btrim(t.predicate) <> ''
  AND btrim(t.object) <> '';

-- Concepts cited by each source, without repetition.
CREATE VIEW source_concepts AS
SELECT user_id, source_id, source_title, subject AS concept FROM concept_links
UNION
SELECT user_id, source_id, source_title, object FROM concept_links;
