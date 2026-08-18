package com.repocare.backend.security;

public record AuthenticatedFirebasePrincipal(
        String uid,
        String email,
        String displayName,
        boolean emailVerified
) {
}
