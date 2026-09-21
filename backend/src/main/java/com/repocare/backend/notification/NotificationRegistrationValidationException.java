package com.repocare.backend.notification;

public class NotificationRegistrationValidationException extends RuntimeException {

    private final String field;

    public NotificationRegistrationValidationException(String field, String message) {
        super(message);
        this.field = field;
    }

    public String field() {
        return field;
    }
}
