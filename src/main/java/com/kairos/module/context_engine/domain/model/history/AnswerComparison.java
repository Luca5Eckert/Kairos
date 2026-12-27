package com.kairos.module.context_engine.domain.model.history;

import com.kairos.module.context_engine.domain.model.history.AnswerSnapshot.RankedPassageSnapshot;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Differences between two answers of the same question. Passages are matched by source and content,
 * because reprocessing a source changes the ids of its chunks.
 */
public record AnswerComparison(
        Answer previous,
        Answer current,
        List<RankedPassageSnapshot> added,
        List<RankedPassageSnapshot> removed,
        List<KeptPassage> kept
) {

    public static AnswerComparison between(Answer previous, Answer current) {
        Map<PassageKey, RankedPassageSnapshot> before = byKey(previous);
        Map<PassageKey, RankedPassageSnapshot> after = byKey(current);

        return new AnswerComparison(
                previous,
                current,
                after.entrySet().stream()
                        .filter(entry -> !before.containsKey(entry.getKey()))
                        .map(Map.Entry::getValue)
                        .toList(),
                before.entrySet().stream()
                        .filter(entry -> !after.containsKey(entry.getKey()))
                        .map(Map.Entry::getValue)
                        .toList(),
                after.entrySet().stream()
                        .filter(entry -> before.containsKey(entry.getKey()))
                        .map(entry -> new KeptPassage(entry.getValue(), before.get(entry.getKey()).rank()))
                        .toList()
        );
    }

    private static Map<PassageKey, RankedPassageSnapshot> byKey(Answer answer) {
        Map<PassageKey, RankedPassageSnapshot> passages = new LinkedHashMap<>();
        answer.snapshot().rankedPassages()
                .forEach(passage -> passages.putIfAbsent(new PassageKey(passage.sourceId(), passage.content()), passage));
        return passages;
    }

    /** A passage present in both answers. Its own rank is the current one. */
    public record KeptPassage(RankedPassageSnapshot passage, int previousRank) {
    }

    private record PassageKey(UUID sourceId, String content) {
    }
}
