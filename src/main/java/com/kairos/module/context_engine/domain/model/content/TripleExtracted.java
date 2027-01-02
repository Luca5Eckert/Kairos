package com.kairos.module.context_engine.domain.model.content;

import java.util.Locale;

public class TripleExtracted {

    private final String key;

    private final String subject;
    private final String predicate;
    private final String object;
    private final double weight;

    private float[] embedding;

    private final Chunk chunk;

    protected TripleExtracted(String key, String subject, String predicate, String object, double weight, Chunk chunk) {
        this.key = key;
        this.subject = subject;
        this.predicate = predicate;
        this.object = object;
        this.weight = weight;
        this.chunk = chunk;
    }

    public static TripleExtracted create(String suject, String predicate, String object, Chunk chunk) {
        return create(suject, predicate, object, 1.0, chunk);
    }

    public static TripleExtracted create(String suject, String predicate, String object, double weight, Chunk chunk) {
        String key = chunk.getId() + ":" + suject + "-" + predicate + "-" + object;
        return new TripleExtracted(key, suject, predicate, object, weight, chunk);
    }

    /**
     * Text used to embed the triple. The key is not suitable because it starts with the chunk UUID.
     */
    public String embeddingText() {
        String readablePredicate = predicate.toLowerCase(Locale.ROOT).replace('_', ' ');
        return subject + " " + readablePredicate + " " + object;
    }

    public void addEmbedding(float[] embedding) {
        if (embedding == null || embedding.length == 0) {
            throw new IllegalArgumentException("Embedding cannot be null or empty");
        }
        this.embedding = embedding;
    }

    public float[] getEmbedding() {
        return embedding;
    }

    public String getKey() {
        return key;
    }

    public String getSuject() {
        return subject;
    }

    public String getPredicate() {
        return predicate;
    }

    public String getObject() {
        return object;
    }

    public double getWeight() {
        return weight;
    }

    public Chunk getChunk() {
        return chunk;
    }

}
