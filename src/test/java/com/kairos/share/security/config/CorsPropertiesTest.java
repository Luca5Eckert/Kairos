package com.kairos.share.security.config;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CorsPropertiesTest {

    @Test
    void ignoresBlankOrigins() {
        assertThat(new CorsProperties(List.of("", " https://app.test ")).allowedOrigins())
                .containsExactly("https://app.test");
        assertThat(new CorsProperties(null).allowedOrigins()).isEmpty();
    }

    @Test
    void rejectsTheWildcard() {
        assertThatThrownBy(() -> new CorsProperties(List.of("*"))).isInstanceOf(IllegalArgumentException.class);
    }
}
