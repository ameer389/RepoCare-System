package com.repocare.backend.alert;

import com.repocare.backend.alert.dto.AlertResponse;
import com.repocare.backend.alert.dto.GetAlertsResponse;
import com.repocare.backend.alert.dto.UpdateAlertStatusRequest;
import com.repocare.backend.common.response.ApiResponse;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/alerts")
public class HealthAlertController {

    private final HealthAlertService healthAlertService;

    public HealthAlertController(HealthAlertService healthAlertService) {
        this.healthAlertService = healthAlertService;
    }

    @GetMapping
    ResponseEntity<ApiResponse<GetAlertsResponse>> getAlerts(
            @AuthenticationPrincipal AuthenticatedFirebasePrincipal principal,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String severity,
            @RequestParam(required = false) String sourceType
    ) {
        return ResponseEntity.ok(ApiResponse.success(
                "Health alerts retrieved successfully.",
                healthAlertService.getAlerts(principal, status, severity, sourceType)));
    }

    @PatchMapping("/{alertId}/status")
    ResponseEntity<ApiResponse<AlertResponse>> updateStatus(
            @AuthenticationPrincipal AuthenticatedFirebasePrincipal principal,
            @PathVariable String alertId,
            @Valid @RequestBody UpdateAlertStatusRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.success(
                "Health alert status updated successfully.",
                healthAlertService.updateStatus(principal, alertId, request.status())));
    }
}
