package com.medusa.core.common.exception;

import java.io.IOException;

/** A request body grew past its limit while it was read; answered with 413 {@code REQUEST_TOO_LARGE}. */
public class RequestTooLargeException extends IOException {

    private final long limit;

    public RequestTooLargeException(long limit) {
        super("The request body is larger than " + limit + " bytes.");
        this.limit = limit;
    }

    /** The limit in bytes. */
    public long limit() {
        return limit;
    }
}
