package com.kairos.module.context_engine.domain.model.knowledge;

import java.util.Locale;

public record Concept(
        String name
) {
    public Concept {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Concept name cannot be null or blank");
        }

        name = name.trim();
    }

    /** Identity of the concept in the graph. Names that differ only in case are the same concept. */
    public String key() {
        return name.toLowerCase(Locale.ROOT);
    }

    public static Concept create(String name) {
        return new Concept(name);
    }
}
