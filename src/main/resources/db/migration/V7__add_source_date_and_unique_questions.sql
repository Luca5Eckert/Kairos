-- Sources created before this migration get the migration date.
ALTER TABLE sources
    ADD COLUMN created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP;

-- Two questions are the same when only case, spacing or final punctuation differ.
CREATE FUNCTION normalize_question(question TEXT) RETURNS TEXT
    LANGUAGE SQL
    IMMUTABLE
    PARALLEL SAFE
    RETURN COALESCE(
        NULLIF(rtrim(btrim(regexp_replace(lower(question), '\s+', ' ', 'g')), ' ?!.'), ''),
        btrim(question)
    );

-- Keep the oldest of each repeated question and move every answer to it.
CREATE TEMPORARY TABLE repeated_questions ON COMMIT DROP AS
SELECT id, kept_id
FROM (
    SELECT id,
           first_value(id) OVER (
               PARTITION BY user_id, normalize_question(text)
               ORDER BY created_at, id
           ) AS kept_id
    FROM questions
) ranked
WHERE id <> kept_id;

UPDATE answers
SET question_id = repeated.kept_id
FROM repeated_questions repeated
WHERE answers.question_id = repeated.id;

DELETE FROM questions
USING repeated_questions repeated
WHERE questions.id = repeated.id;

-- The hash keeps long questions within the index size limit.
CREATE UNIQUE INDEX uk_questions_user_normalized_text
    ON questions (user_id, md5(normalize_question(text)));
