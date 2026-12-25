-- Position of the chunk in sources.content, in UTF-16 units as used by Java and JavaScript.
-- Chunks created before this migration keep NULL.
ALTER TABLE chunks
    ADD COLUMN start_offset INTEGER,
    ADD COLUMN end_offset INTEGER,
    ADD CONSTRAINT ck_chunks_offsets CHECK (
        (start_offset IS NULL AND end_offset IS NULL)
        OR (start_offset IS NOT NULL AND end_offset IS NOT NULL AND start_offset >= 0 AND end_offset > start_offset)
    );
