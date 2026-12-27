package com.kairos.module.context_engine.domain.model;

/**
 * @param subjectMention subject exactly as written in the text, or null when unknown
 * @param objectMention  object exactly as written in the text, or null when unknown
 */
public record Triple(
        String subject,
        String predicate,
        String object,
        double weight,
        String subjectMention,
        String objectMention
) {
    public Triple(String subject, String predicate, String object, double weight) {
        this(subject, predicate, object, weight, null, null);
    }

    public Triple(String subject, String predicate, String object) {
        this(subject, predicate, object, 1.0);
    }
}
