package com.repocare.backend.sensor.medtronic;

import com.repocare.backend.common.response.ApiResponse;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import com.repocare.backend.sensor.medtronic.dto.ConnectMedtronicRequest;
import com.repocare.backend.sensor.medtronic.dto.ConnectMedtronicResponse;
import com.repocare.backend.sensor.medtronic.dto.MedtronicStatusResponse;
import jakarta.validation.Valid;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Medtronic connection endpoints. Registered only when {@code repocare.medtronic.enabled=true}. Every route requires a
 * Firebase ID token; the uid always comes from the verified principal, never from the request.
 */
@RestController
@RequestMapping(MedtronicController.BASE_PATH)
@ConditionalOnProperty(prefix = "repocare.medtronic", name = "enabled", havingValue = "true")
public class MedtronicController {

    public static final String BASE_PATH = "/api/v1/devices/medtronic";

    private final MedtronicOAuthService oauthService;
    private final MedtronicConnectionService connectionService;

    public MedtronicController(MedtronicOAuthService oauthService, MedtronicConnectionService connectionService) {
        this.oauthService = oauthService;
        this.connectionService = connectionService;
    }

    /** Starts a connection or reconnect. The existing connection is unchanged until completion succeeds. */
    @PostMapping("/connect")
    ResponseEntity<ApiResponse<ConnectMedtronicResponse>> connect(
            @AuthenticationPrincipal AuthenticatedFirebasePrincipal principal,
            @Valid @RequestBody ConnectMedtronicRequest request
    ) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.success("Medtronic authorization started.",
                        oauthService.startAuthorization(principal.uid(), request)));
    }

    @GetMapping("/status")
    ResponseEntity<ApiResponse<MedtronicStatusResponse>> status(
            @AuthenticationPrincipal AuthenticatedFirebasePrincipal principal
    ) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.success("Medtronic status retrieved successfully.",
                        connectionService.status(principal.uid())));
    }

    @DeleteMapping("/connection")
    ResponseEntity<ApiResponse<MedtronicStatusResponse>> disconnect(
            @AuthenticationPrincipal AuthenticatedFirebasePrincipal principal
    ) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.success("Medtronic disconnected. Stored data was kept.",
                        connectionService.disconnect(principal.uid())));
    }
}
