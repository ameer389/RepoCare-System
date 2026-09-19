package com.repocare.backend.alert.dto;

import jakarta.validation.constraints.NotBlank;

public record UpdateAlertStatusRequest(
        @NotBlank(message = "Status is required.") String status
) {
}
