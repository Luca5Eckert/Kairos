package com.kairos.module.context_engine.domain.model.content;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class SourceSegmentTest {

    @Test
    void rejectsBlankTextAndRangesThatDoNotMatch() {
        assertThatIllegalArgumentException().isThrownBy(() -> new SourceSegment(null, 0, 0));
        assertThatIllegalArgumentException().isThrownBy(() -> new SourceSegment(" ", 0, 1));
        assertThatIllegalArgumentException().isThrownBy(() -> new SourceSegment("abc", -1, 2));
        assertThatIllegalArgumentException().isThrownBy(() -> new SourceSegment("abc", 0, 2));
    }
}
