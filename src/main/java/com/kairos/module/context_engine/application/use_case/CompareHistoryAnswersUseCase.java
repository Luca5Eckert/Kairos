package com.kairos.module.context_engine.application.use_case;

import com.kairos.share.security.context.RequestContextProvider;
import com.kairos.module.context_engine.domain.model.history.Answer;
import com.kairos.module.context_engine.domain.model.history.AnswerComparison;
import com.kairos.module.context_engine.domain.port.repository.HistoryRepository;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
@RequiredArgsConstructor
public class CompareHistoryAnswersUseCase {

    private static final String NOT_FOUND_MESSAGE = "History resource not found";

    private final HistoryRepository historyRepository;
    private final RequestContextProvider requestContextProvider;

    /** Compares two answers of the same question, whatever the order in which they are given. */
    public AnswerComparison execute(UUID answerId, UUID otherAnswerId) {
        UUID userId = requestContextProvider.getRequestContext().userId();
        Answer first = find(answerId, userId);
        Answer second = find(otherAnswerId, userId);
        if (!first.questionId().equals(second.questionId())) {
            throw new EntityNotFoundException(NOT_FOUND_MESSAGE);
        }
        return first.createdAt().isAfter(second.createdAt())
                ? AnswerComparison.between(second, first)
                : AnswerComparison.between(first, second);
    }

    private Answer find(UUID answerId, UUID userId) {
        return historyRepository.findAnswerByIdAndUserId(answerId, userId)
                .orElseThrow(() -> new EntityNotFoundException(NOT_FOUND_MESSAGE));
    }
}
