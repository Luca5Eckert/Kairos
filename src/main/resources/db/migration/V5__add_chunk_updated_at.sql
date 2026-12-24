-- Last time a chunk changed. Lets the application find processing that was abandoned.
ALTER TABLE chunks
    ADD COLUMN updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP;

CREATE INDEX idx_chunks_unfinished_source
    ON chunks (source_id)
    WHERE processing_status IN ('PENDING', 'PROCESSING');
