package com.kairos.module.context_engine.domain.model.projection;

/**
 * Differences between the graph and PostgreSQL. In a dry run they were only found, otherwise also fixed.
 *
 * @param unknownWeights created triples whose weight is in neither store, so they got the default one
 */
public record ProjectionChanges(
        ElementChanges passages,
        ElementChanges contains,
        ElementChanges triples,
        long unknownWeights
) {
    public static final ProjectionChanges NONE =
            new ProjectionChanges(ElementChanges.NONE, ElementChanges.NONE, ElementChanges.NONE, 0);

    public ProjectionChanges plus(ProjectionChanges other) {
        return new ProjectionChanges(
                passages.plus(other.passages),
                contains.plus(other.contains),
                triples.plus(other.triples),
                unknownWeights + other.unknownWeights
        );
    }

    public boolean isEmpty() {
        return passages.total() + contains.total() + triples.total() == 0;
    }

    @Override
    public String toString() {
        return "passages[" + passages + "] contains[" + contains + "] triples[" + triples
                + "] unknownWeights=" + unknownWeights;
    }
}
