package com.repocare.backend.meal;

import org.springframework.http.HttpStatus;

final class MealRequestException extends RuntimeException {

    private final HttpStatus status;
    private final String field;

    MealRequestException(HttpStatus status, String field, String message) {
        super(message);
        this.status = status;
        this.field = field;
    }

    HttpStatus status() {
        return status;
    }

    String field() {
        return field;
    }
}
