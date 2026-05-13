package com.repocare.backend.security;

import org.springframework.stereotype.Component;

@Component
public class FirebaseTokenVerifier {
    public boolean verify(String idToken) {
        return idToken != null && !idToken.isBlank();
    }
}

