package com.kairos.module.context_engine.domain.model.history;

import java.time.Instant;
import java.util.UUID;

/**
 * @param hasAnswer whether the latest execution found any passage, or null when none was completed
 *                  or when the graph was unavailable and nothing was found without it
 */
public record QuestionHistory(
        UUID id,
        UUID userId,
        String text,
        Instant createdAt,
        long answerCount,
        Instant latestAnswerAt,
        Boolean hasAnswer
) {
    public QuestionHistory {
        if (id == null || userId == null || text == null || text.isBlank() || createdAt == null
                || answerCount < 0) {
            throw new IllegalArgumentException("Question history fields are invalid");
        }
        text = text.trim();
    }
}
