package com.threadtrace.application.passport;

public final class PublicPassportUnavailableException extends RuntimeException {
    public PublicPassportUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
