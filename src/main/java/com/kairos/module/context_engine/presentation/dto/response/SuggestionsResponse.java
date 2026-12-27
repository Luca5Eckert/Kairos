package com.kairos.module.context_engine.presentation.dto.response;

import com.kairos.module.context_engine.domain.model.suggestion.Suggestions;

import java.util.List;
import java.util.UUID;

public record SuggestionsResponse(
        List<QuestionSuggestionResponse> questions,
        List<ConceptSuggestionResponse> concepts,
        List<SourceSuggestionResponse> sources
) {

    public static SuggestionsResponse of(Suggestions suggestions) {
        return new SuggestionsResponse(
                suggestions.questions().stream()
                        .map(question -> new QuestionSuggestionResponse(question.questionId(), question.text()))
                        .toList(),
                suggestions.concepts().stream()
                        .map(concept -> new ConceptSuggestionResponse(concept.name(), concept.sourceCount()))
                        .toList(),
                suggestions.sources().stream()
                        .map(source -> new SourceSuggestionResponse(source.sourceId(), source.title()))
                        .toList()
        );
    }

    public record QuestionSuggestionResponse(UUID questionId, String text) {
    }

    public record ConceptSuggestionResponse(String name, int sourceCount) {
    }

    public record SourceSuggestionResponse(UUID sourceId, String title) {
    }
}
