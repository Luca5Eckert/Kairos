package com.kairos.module.context_engine.application.use_case;

import com.kairos.module.context_engine.domain.model.suggestion.Suggestions;
import com.kairos.module.context_engine.domain.port.repository.KnowledgeReadRepository;
import com.kairos.share.security.context.RequestContextProvider;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
@RequiredArgsConstructor
public class GetSuggestionsUseCase {

    private static final int MIN_LENGTH = 2;
    private static final int LIMIT_PER_TYPE = 5;

    private final KnowledgeReadRepository knowledgeReadRepository;
    private final RequestContextProvider requestContextProvider;

    /** Returns nothing until the text is long enough to be useful. */
    public Suggestions execute(String text) {
        String typed = text.strip();
        if (typed.length() < MIN_LENGTH) {
            return Suggestions.empty();
        }
        UUID userId = requestContextProvider.getRequestContext().userId();
        return knowledgeReadRepository.findSuggestions(userId, typed, LIMIT_PER_TYPE);
    }
}
