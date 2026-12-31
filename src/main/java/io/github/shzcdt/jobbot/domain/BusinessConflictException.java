package io.github.shzcdt.jobbot.domain;

public class BusinessConflictException extends IllegalStateException {

    public BusinessConflictException(String message) {
        super(message);
    }
}
