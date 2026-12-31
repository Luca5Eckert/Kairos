package com.kairos.module.context_engine.domain.port.failure;

import com.kairos.module.context_engine.domain.model.content.retry.ChunkFailureCode;

public interface ChunkFailureClassifier {

    ChunkFailureCode classify(Throwable failure);
}
