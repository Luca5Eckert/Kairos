package com.kairos.share.limits;

import java.util.Locale;

/** Limits applied before a request starts expensive work. */
public enum Limit {
    BODY("The request body must have at most %d bytes"),
    TITLE("The title must have at most %d characters"),
    CONTENT("The content must have at most %d characters"),
    QUESTION("The question must have at most %d characters"),
    CHUNKS("The source must be split into at most %d chunks"),
    SOURCES("Each user can have at most %d sources");

    private final String message;

    Limit(String message) {
        this.message = message;
    }

    String message(long maximum) {
        return message.formatted(maximum);
    }

    /** Label used in metrics. */
    public String reason() {
        return name().toLowerCase(Locale.ROOT);
    }
}
