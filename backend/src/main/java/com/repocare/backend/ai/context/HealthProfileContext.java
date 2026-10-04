package com.repocare.backend.ai.context;

import java.util.List;

public record HealthProfileContext(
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
