package com.repocare.backend.security;

public interface FirebaseTokenVerifier {

    AuthenticatedFirebasePrincipal verify(String idToken);
}
