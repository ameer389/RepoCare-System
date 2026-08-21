package com.repocare.backend.profile.dto;

public record UpdateProfileResponse(
        Boolean success,
        String message,
        String updatedAt
) {
}
