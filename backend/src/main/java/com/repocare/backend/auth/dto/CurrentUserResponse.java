package com.repocare.backend.auth.dto;

public record CurrentUserResponse(
        String uid,
        String email,
        String displayName,
        Boolean profileCompleted
) {
}
