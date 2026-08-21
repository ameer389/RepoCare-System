package com.repocare.backend.profile.dto;

import com.repocare.backend.common.validation.NoDuplicateValues;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import java.util.List;

public record UpdateProfileRequest(
        @NotBlank
        String fullName,

        @NotNull
        @Positive
        Integer age,

        @NotBlank
        @Pattern(regexp = "MALE|FEMALE")
        String gender,

        @NotNull
        @DecimalMin(value = "0.0", inclusive = false)
        Double heightCm,

        @NotNull
        @DecimalMin(value = "0.0", inclusive = false)
        Double weightKg,

        @NoDuplicateValues
        List<String> chronicConditions,

        @NoDuplicateValues
        List<String> healthGoals,

        @NoDuplicateValues
        List<String> allergies,

        @NoDuplicateValues
        List<String> medications
) {
}
