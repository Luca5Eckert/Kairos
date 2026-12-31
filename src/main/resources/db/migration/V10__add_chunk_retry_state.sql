-- State of the automatic retries. Chunks that failed before this migration have no date for the next retry,
-- so they still need a manual one.
ALTER TABLE chunks
    ADD COLUMN failed_attempts INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN last_failed_at  TIMESTAMP WITH TIME ZONE,
    ADD COLUMN next_retry_at   TIMESTAMP WITH TIME ZONE,
    ADD COLUMN failure_code    TEXT,
    ADD CONSTRAINT ck_chunks_failed_attempts CHECK (failed_attempts >= 0);

CREATE INDEX idx_chunks_next_retry
    ON chunks (next_retry_at)
    WHERE processing_status = 'FAILED';
