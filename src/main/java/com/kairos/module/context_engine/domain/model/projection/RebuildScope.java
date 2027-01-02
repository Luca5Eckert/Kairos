package com.kairos.module.context_engine.domain.model.projection;

import java.util.UUID;

public sealed interface RebuildScope {

    record OneSource(UUID sourceId) implements RebuildScope {
    }

    record OneUser(UUID userId) implements RebuildScope {
    }

    record Everything() implements RebuildScope {
    }
}
