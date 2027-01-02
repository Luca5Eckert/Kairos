package com.kairos.module.context_engine.domain.model.projection;

public record ElementChanges(long created, long updated, long removed) {

    public static final ElementChanges NONE = new ElementChanges(0, 0, 0);

    public ElementChanges plus(ElementChanges other) {
        return new ElementChanges(created + other.created, updated + other.updated, removed + other.removed);
    }

    public long total() {
        return created + updated + removed;
    }

    @Override
    public String toString() {
        return "+" + created + " ~" + updated + " -" + removed;
    }
}
