package com.kairos.module.context_engine.infrastructure.embedding.onnx;

import ai.djl.huggingface.tokenizers.HuggingFaceTokenizer;
import com.kairos.module.context_engine.domain.port.embedding.TokenCounter;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class OnnxTokenCounter implements TokenCounter {

    /** {@code [CLS]} and {@code [SEP]}. */
    private static final int SPECIAL_TOKENS = 2;

    private final HuggingFaceTokenizer tokenizer;

    @Override
    public int count(String text) {
        return tokenizer.encode(text, false, false).getIds().length;
    }

    @Override
    public int limit() {
        return OnnxEmbeddingProvider.MAX_SEQUENCE_LENGTH - SPECIAL_TOKENS;
    }
}
