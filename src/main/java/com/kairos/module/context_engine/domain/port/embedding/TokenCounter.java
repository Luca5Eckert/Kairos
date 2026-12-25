package com.kairos.module.context_engine.domain.port.embedding;

/**
 * Counts tokens the same way the embedding model does.
 */
public interface TokenCounter {

    /** Tokens in the text, without the special tokens added by the model. */
    int count(String text);

    /** Largest text, in tokens, that the model embeds without truncation. */
    int limit();
}
