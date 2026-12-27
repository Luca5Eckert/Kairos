package com.kairos.module.context_engine.presentation.dto.response;

import com.kairos.module.context_engine.domain.model.history.AnswerSnapshot;
import com.kairos.module.context_engine.domain.model.retrieval.path.PathStep;

import java.util.UUID;

/**
 * @param reversed true when the source states the relation from {@code to} to {@code from}
 */
public record PathStepResponse(String from, String predicate, String to, boolean reversed, UUID chunkId) {

    public static PathStepResponse of(PathStep step) {
        return new PathStepResponse(step.from(), step.predicate(), step.to(), step.reversed(), step.chunkId());
    }

    public static PathStepResponse of(AnswerSnapshot.PathStepSnapshot step) {
        return new PathStepResponse(step.from(), step.predicate(), step.to(), step.reversed(), step.chunkId());
    }
}
