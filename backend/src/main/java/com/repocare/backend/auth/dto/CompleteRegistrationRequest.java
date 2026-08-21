package com.repocare.backend.auth.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.util.List;

public record CompleteRegistrationRequest(
        @NotBlank
        String fullName,

        @NotNull
        @Min(1)
        @Max(120)
        Integer age,

        @NotBlank
        @Pattern(regexp = "MALE|FEMALE")
        String gender,

        @NotNull
        @DecimalMin(value = "30.0", inclusive = false)
        Double heightCm,

        @NotNull
        @DecimalMin(value = "1.0", inclusive = false)
        Double weightKg,

        List<String> chronicConditions,

        List<String> healthGoals
) {
}
