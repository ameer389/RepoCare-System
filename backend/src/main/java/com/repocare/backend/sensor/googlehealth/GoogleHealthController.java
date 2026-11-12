package com.repocare.backend.sensor.googlehealth;

import com.repocare.backend.common.response.ApiError;
import com.repocare.backend.common.response.ApiResponse;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import com.repocare.backend.sensor.googlehealth.dto.ConnectGoogleHealthResponse;
import com.repocare.backend.sensor.googlehealth.dto.GoogleHealthStatusResponse;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Google Health connection endpoints. Registered only when {@code repocare.google-health.enabled=true}.
 * All routes require a Firebase ID token except {@code GET /callback}, which Google calls in the user's browser and
 * which is protected by the single-use OAuth state.
 */
@RestController
@RequestMapping(GoogleHealthController.BASE_PATH)
@ConditionalOnProperty(prefix = "repocare.google-health", name = "enabled", havingValue = "true")
public class GoogleHealthController {

    public static final String BASE_PATH = "/api/v1/devices/google-health";
    public static final String CALLBACK_PATH = BASE_PATH + "/callback";
    private static final Logger LOGGER = LoggerFactory.getLogger(GoogleHealthController.class);

    private final GoogleHealthOAuthService oauthService;
    private final GoogleHealthConnectionService connectionService;

    public GoogleHealthController(
            GoogleHealthOAuthService oauthService,
            GoogleHealthConnectionService connectionService
    ) {
        this.oauthService = oauthService;
        this.connectionService = connectionService;
    }

    @PostMapping("/connect")
    ResponseEntity<ApiResponse<ConnectGoogleHealthResponse>> connect(
            @AuthenticationPrincipal AuthenticatedFirebasePrincipal principal
    ) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.success("Google Health authorization started.",
                        oauthService.startAuthorization(principal.uid())));
    }

    @GetMapping("/callback")
    ResponseEntity<Void> callback(
            @RequestParam(required = false) String code,
            @RequestParam(required = false) String state,
            @RequestParam(required = false) String error
    ) {
        return ResponseEntity.status(HttpStatus.FOUND)
                .header(HttpHeaders.LOCATION, oauthService.completeAuthorization(code, state, error).toString())
                .cacheControl(CacheControl.noStore())
                .header("Referrer-Policy", "no-referrer")
                .build();
    }

    @GetMapping("/status")
    ResponseEntity<ApiResponse<GoogleHealthStatusResponse>> status(
            @AuthenticationPrincipal AuthenticatedFirebasePrincipal principal
    ) {
        return ResponseEntity.ok(ApiResponse.success("Google Health status retrieved successfully.",
                connectionService.status(principal.uid())));
    }

    @DeleteMapping("/connection")
    ResponseEntity<ApiResponse<GoogleHealthStatusResponse>> disconnect(
            @AuthenticationPrincipal AuthenticatedFirebasePrincipal principal
    ) {
        return ResponseEntity.ok(ApiResponse.success("Google Health disconnected. Stored data was kept.",
                connectionService.disconnect(principal.uid())));
    }

    @ExceptionHandler(GoogleHealthConflictException.class)
    ResponseEntity<ApiResponse<Void>> handleConflict(GoogleHealthConflictException exception) {
        List<ApiError> errors = exception.reason() == null
                ? null
                : List.of(new ApiError("googleHealth", exception.reason()));
        return ResponseEntity.status(HttpStatus.CONFLICT).body(ApiResponse.failure(exception.getMessage(), errors));
    }

    @ExceptionHandler(GoogleHealthApiException.class)
    ResponseEntity<ApiResponse<Void>> handleUpstream(GoogleHealthApiException exception) {
        LOGGER.warn("Google Health upstream failure: status={} reason={}", exception.httpStatus(), exception.reason());
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                .body(ApiResponse.failure("Google Health is temporarily unavailable. Please try again later.", null));
    }
}
