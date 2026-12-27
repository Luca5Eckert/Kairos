package com.kairos.module.context_engine.domain.model.content.reading;

import java.util.List;
import java.util.UUID;

/** Another source of the same user that cites the same concepts. */
public record RelatedSource(UUID sourceId, String title, List<String> sharedConcepts) {
}
