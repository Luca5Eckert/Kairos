package com.kairos.module.context_engine.domain.model.suggestion;

import java.util.List;
import java.util.UUID;

/** Items of the user that match what is being typed. */
public record Suggestions(
        List<QuestionSuggestion> questions,
        List<ConceptSuggestion> concepts,
        List<SourceSuggestion> sources
) {

    public static Suggestions empty() {
        return new Suggestions(List.of(), List.of(), List.of());
    }

    public record QuestionSuggestion(UUID questionId, String text) {
    }

    public record ConceptSuggestion(String name, int sourceCount) {
    }

    public record SourceSuggestion(UUID sourceId, String title) {
    }
}
