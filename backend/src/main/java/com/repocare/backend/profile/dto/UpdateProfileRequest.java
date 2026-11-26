package com.repocare.backend.profile.dto;

import com.repocare.backend.common.validation.NoDuplicateValues;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

/** Bounds are shared with CompleteRegistrationRequest (shared/dto-specs/profile/UpdateProfileRequest.md). */
public record UpdateProfileRequest(
        @NotBlank
        @Size(max = 100)
        String fullName,

        @NotNull
        @Min(1)
        @Max(120)
        Integer age,

        @NotBlank
        @Pattern(regexp = "MALE|FEMALE")
        String gender,

        @NotNull
        @DecimalMin("50.0")
        @DecimalMax("250.0")
        Double heightCm,

        @NotNull
        @DecimalMin("2.0")
        @DecimalMax("400.0")
        Double weightKg,

        @Size(max = 20)
        @NoDuplicateValues
        List<@NotBlank @Size(max = 100) String> chronicConditions,

        @Size(max = 20)
        @NoDuplicateValues
        List<@NotBlank @Size(max = 100) String> healthGoals,

        @Size(max = 20)
        @NoDuplicateValues
        List<@NotBlank @Size(max = 100) String> allergies,

        @Size(max = 20)
        @NoDuplicateValues
        List<@NotBlank @Size(max = 100) String> medications
) {
}
