package com.repocare.backend.security;

import org.springframework.security.core.AuthenticationException;

public class FirebaseTokenVerificationException extends AuthenticationException {

    public FirebaseTokenVerificationException(String message, Throwable cause) {
        super(message, cause);
    }

    public FirebaseTokenVerificationException(String message) {
        super(message);
    }
}
