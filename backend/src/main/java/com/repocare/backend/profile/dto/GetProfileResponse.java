package com.repocare.backend.profile.dto;

import java.util.List;

public record GetProfileResponse(
        String uid,
        String email,
        String fullName,
        Integer age,
        String gender,
        Double heightCm,
        Double weightKg,
        List<String> chronicConditions,
        List<String> healthGoals,
        List<String> allergies,
        List<String> medications
) {
}
