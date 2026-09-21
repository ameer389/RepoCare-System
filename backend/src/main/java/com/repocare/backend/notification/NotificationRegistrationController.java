package com.repocare.backend.notification;

import com.repocare.backend.common.response.ApiResponse;
import com.repocare.backend.notification.dto.RegisterNotificationRequest;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/notifications/registration")
public class NotificationRegistrationController {

    private final NotificationRegistrationService service;

    public NotificationRegistrationController(NotificationRegistrationService service) {
        this.service = service;
    }

    @PutMapping
    ResponseEntity<ApiResponse<Void>> register(
            @AuthenticationPrincipal AuthenticatedFirebasePrincipal principal,
            @RequestBody RegisterNotificationRequest request
    ) {
        service.register(principal, request);
        return ResponseEntity.ok(ApiResponse.success("Notification registration saved successfully.", null));
    }

    @DeleteMapping("/{installationId}")
    ResponseEntity<ApiResponse<Void>> unregister(
            @AuthenticationPrincipal AuthenticatedFirebasePrincipal principal,
            @PathVariable String installationId
    ) {
        service.unregister(principal, installationId);
        return ResponseEntity.ok(ApiResponse.success("Notification registration removed successfully.", null));
    }
}
