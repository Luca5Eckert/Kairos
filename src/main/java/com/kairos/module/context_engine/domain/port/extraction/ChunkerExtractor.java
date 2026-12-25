package com.kairos.module.context_engine.domain.port.extraction;

import com.kairos.module.context_engine.domain.model.content.SourceSegment;

import java.util.List;

public interface ChunkerExtractor {

    /**
     * Splits a source into ordered segments that do not overlap. Only whitespace is left out between them.
     */
    List<SourceSegment> extract(String content);
}
