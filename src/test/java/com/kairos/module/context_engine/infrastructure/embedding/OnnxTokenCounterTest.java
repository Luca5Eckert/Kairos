package com.kairos.module.context_engine.infrastructure.embedding;

import ai.djl.huggingface.tokenizers.HuggingFaceTokenizer;
import com.kairos.module.context_engine.domain.model.content.SourceSegment;
import com.kairos.module.context_engine.infrastructure.config.ChunkingProperties;
import com.kairos.module.context_engine.infrastructure.embedding.onnx.OnnxTokenCounter;
import com.kairos.module.context_engine.infrastructure.embedding.onnx.config.EmbeddingConfig;
import com.kairos.module.context_engine.infrastructure.extraction.ChunkerExtractorAdapter;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Uses the tokenizer file shipped with the application. */
class OnnxTokenCounterTest {

    private static final String SENTENCE = "Às 14h12 o relay publicou, de novo, o evento duplicado. ";

    private static HuggingFaceTokenizer tokenizer;
    private static OnnxTokenCounter counter;

    @BeforeAll
    static void loadTokenizer() throws IOException {
        tokenizer = EmbeddingConfig.createTokenizer(Path.of("src/main/resources/model/tokenizer.json"));
        counter = new OnnxTokenCounter(tokenizer);
    }

    @AfterAll
    static void closeTokenizer() {
        tokenizer.close();
    }

    @Test
    void tokenizerNeitherTruncatesNorPads() {
        assertThat(tokenizer.encode("outbox").getIds()).hasSizeLessThan(10);
        assertThat(tokenizer.encode("outbox ".repeat(300)).getIds()).hasSizeGreaterThan(300);
    }

    @Test
    void countLeavesSpecialTokensOut() {
        assertThat(counter.count(SENTENCE)).isEqualTo(tokenizer.encode(SENTENCE).getIds().length - 2);
        assertThat(counter.limit()).isEqualTo(254);
    }

    @Test
    void tokensOfNeighborsCanBeAdded() {
        assertThat(counter.count(SENTENCE.repeat(20))).isEqualTo(counter.count(SENTENCE) * 20);
    }

    @Test
    void chunksFitTheConfiguredLimitWithTheRealTokenizer() {
        String content = SENTENCE.repeat(40) + "\n\n" + "a.b/".repeat(200) + "\n\n" + "palavra ".repeat(500);

        List<SourceSegment> segments = new ChunkerExtractorAdapter(counter, new ChunkingProperties(200, 20))
                .extract(content);

        assertThat(segments).hasSizeGreaterThan(5).allSatisfy(segment -> {
            assertThat(counter.count(segment.text())).isBetween(1, 200);
            assertThat(content.substring(segment.start(), segment.end())).isEqualTo(segment.text());
        });
    }
}
