package com.kairos.module.context_engine.presentation.dto.response;

import com.kairos.module.context_engine.domain.model.history.Answer;
import com.kairos.module.context_engine.domain.model.history.AnswerComparison;
import com.kairos.module.context_engine.presentation.dto.response.AnswerHistoryResponse.RankedPassageResponse;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record AnswerComparisonResponse(
        ComparedAnswerResponse previous,
        ComparedAnswerResponse current,
        List<RankedPassageResponse> added,
        List<RankedPassageResponse> removed,
        List<KeptPassageResponse> kept
) {

    public static AnswerComparisonResponse of(AnswerComparison comparison) {
        return new AnswerComparisonResponse(
                ComparedAnswerResponse.of(comparison.previous()),
                ComparedAnswerResponse.of(comparison.current()),
                comparison.added().stream().map(RankedPassageResponse::of).toList(),
                comparison.removed().stream().map(RankedPassageResponse::of).toList(),
                comparison.kept().stream().map(KeptPassageResponse::of).toList()
        );
    }

    public record ComparedAnswerResponse(UUID answerId, Instant createdAt) {
        static ComparedAnswerResponse of(Answer answer) {
            return new ComparedAnswerResponse(answer.id(), answer.createdAt());
        }
    }

    public record KeptPassageResponse(RankedPassageResponse passage, int previousRank) {
        static KeptPassageResponse of(AnswerComparison.KeptPassage kept) {
            return new KeptPassageResponse(RankedPassageResponse.of(kept.passage()), kept.previousRank());
        }
    }
}
