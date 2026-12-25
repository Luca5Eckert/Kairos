package com.kairos.module.context_engine.infrastructure.semantic;

import com.kairos.module.context_engine.domain.model.content.SourceSegment;
import com.kairos.module.context_engine.domain.port.embedding.TokenCounter;
import com.kairos.module.context_engine.infrastructure.config.ChunkingProperties;
import com.kairos.module.context_engine.infrastructure.extraction.ChunkerExtractorAdapter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ChunkerExtractorAdapterTest {

    /** One token for every four characters of a word, rounded up. */
    private static final TokenCounter COUNTER = new TokenCounter() {
        @Override
        public int count(String text) {
            int tokens = 0;
            for (String word : text.strip().split("\\s+")) {
                tokens += (word.length() + 3) / 4;
            }
            return tokens;
        }

        @Override
        public int limit() {
            return 254;
        }
    };

    private static ChunkerExtractorAdapter chunker(int maxTokens, int minTokens) {
        return new ChunkerExtractorAdapter(COUNTER, new ChunkingProperties(maxTokens, minTokens));
    }

    private static List<String> split(String content, int maxTokens, int minTokens) {
        List<SourceSegment> segments = chunker(maxTokens, minTokens).extract(content);
        int previousEnd = 0;
        for (SourceSegment segment : segments) {
            assertThat(content.substring(segment.start(), segment.end())).isEqualTo(segment.text());
            assertThat(content.substring(previousEnd, segment.start())).isBlank();
            assertThat(COUNTER.count(segment.text())).isLessThanOrEqualTo(maxTokens);
            previousEnd = segment.end();
        }
        assertThat(content.substring(previousEnd)).isBlank();
        return segments.stream().map(SourceSegment::text).toList();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\t", "\n\n"})
    void returnsNothingForBlankContent(String content) {
        assertThat(chunker(200, 20).extract(content)).isEmpty();
    }

    @Test
    void keepsOneParagraphWhole() {
        assertThat(split("  O outbox evita perder eventos.\n", 50, 2))
                .containsExactly("O outbox evita perder eventos.");
    }

    @ParameterizedTest
    @ValueSource(strings = {"\n\n", "\r\n\r\n", "\n  \t\n\n"})
    void separatesParagraphsByBlankLines(String separator) {
        assertThat(split("Primeiro parágrafo aqui." + separator + "Segundo parágrafo aqui.", 50, 2))
                .containsExactly("Primeiro parágrafo aqui.", "Segundo parágrafo aqui.");
    }

    @ParameterizedTest
    @ValueSource(strings = {"\n", "\r\n"})
    void keepsSingleLineBreaksInsideTheParagraph(String lineBreak) {
        String content = "Primeira linha." + lineBreak + "Segunda linha.";

        assertThat(split(content, 50, 2)).containsExactly(content);
    }

    @Test
    void splitsLongParagraphBetweenSentences() {
        assertThat(split("Um dois três quatro. Cinco seis sete oito. Nove dez onze doze.", 12, 1))
                .containsExactly("Um dois três quatro. Cinco seis sete oito.", "Nove dez onze doze.");
    }

    @Test
    void splitsLongSentenceBetweenWords() {
        String content = IntStream.range(0, 100).mapToObj(i -> "coração" + i).collect(Collectors.joining(" "));

        List<String> chunks = split(content, 30, 2);

        assertThat(chunks).hasSizeGreaterThan(1);
        assertThat(String.join(" ", chunks)).isEqualTo(content);
    }

    @Test
    void cutsOnlyTheWordThatDoesNotFit() {
        String content = "antes " + "x".repeat(100) + " depois";

        List<String> chunks = split(content, 10, 1);

        assertThat(chunks.getFirst()).startsWith("antes");
        assertThat(chunks.getLast()).endsWith("depois");
        assertThat(String.join("", chunks).replace(" ", "")).isEqualTo(content.replace(" ", ""));
    }

    @Test
    void neverCutsASurrogatePair() {
        assertThat(split("a" + "😀".repeat(50), 3, 1))
                .allSatisfy(chunk -> {
                    assertThat(Character.isLowSurrogate(chunk.charAt(0))).isFalse();
                    assertThat(Character.isHighSurrogate(chunk.charAt(chunk.length() - 1))).isFalse();
                });
    }

    @Test
    void joinsHeadingToTheTextBelow() {
        assertThat(split("Contexto\n\nO relay publicou o mesmo evento duas vezes.\n\nO consumidor criou dois pedidos iguais.", 25, 5))
                .containsExactly("Contexto\n\nO relay publicou o mesmo evento duas vezes.",
                        "O consumidor criou dois pedidos iguais.");
    }

    @Test
    void joinsShortEndingToTheTextAbove() {
        assertThat(split("O relay publicou o mesmo evento duas vezes.\n\nFim.", 25, 5))
                .containsExactly("O relay publicou o mesmo evento duas vezes.\n\nFim.");
    }

    @Test
    void keepsShortParagraphAloneWhenNoNeighborFits() {
        String large = "abcd ".repeat(10).strip();

        assertThat(split(large + "\n\nFim\n\n" + large, 10, 5)).containsExactly(large, "Fim", large);
    }

    @Test
    void joinsManyShortParagraphsWithoutExceedingTheLimit() {
        String content = IntStream.range(0, 60).mapToObj(i -> "item " + i).collect(Collectors.joining("\n\n"));

        assertThat(split(content, 30, 10)).hasSizeLessThan(20);
    }

    @Test
    void rejectsLimitAboveTheModel() {
        assertThatThrownBy(() -> chunker(255, 20))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("254");
    }

    @Test
    void propertiesUseDefaultsAndRejectInvertedLimits() {
        assertThat(new ChunkingProperties(0, 0)).isEqualTo(new ChunkingProperties(200, 20));
        assertThatThrownBy(() -> new ChunkingProperties(10, 20)).isInstanceOf(IllegalArgumentException.class);
    }
}
