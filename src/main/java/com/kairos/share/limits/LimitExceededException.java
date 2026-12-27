package com.kairos.share.limits;

/** The request went over a limit. The message never has the content that was received. */
public class LimitExceededException extends RuntimeException {

    private final Limit limit;

    public LimitExceededException(Limit limit, long maximum) {
        super(limit.message(maximum));
        this.limit = limit;
    }

    public Limit limit() {
        return limit;
    }

    public static void check(Limit limit, long value, long maximum) {
        if (value > maximum) {
            throw new LimitExceededException(limit, maximum);
        }
    }
}
