package com.repocare.backend.glucose.nightscout;

import com.repocare.backend.common.response.ApiError;
import com.repocare.backend.common.response.ApiResponse;
import com.repocare.backend.glucose.nightscout.dto.NightscoutDtos.ConnectRequest;
import com.repocare.backend.glucose.nightscout.dto.NightscoutDtos.CoverageResponse;
import com.repocare.backend.glucose.nightscout.dto.NightscoutDtos.GlucoseResponse;
import com.repocare.backend.glucose.nightscout.dto.NightscoutDtos.StatusResponse;
import com.repocare.backend.glucose.nightscout.dto.NightscoutDtos.SyncResponse;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import jakarta.validation.Valid;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Nightscout endpoints (shared/api-contracts/nightscout.md). Registered only when
 * {@code repocare.nightscout.enabled=true}. Every route requires a Firebase ID token and is scoped to that user.
 */
@RestController
@RequestMapping(NightscoutController.BASE_PATH)
@ConditionalOnProperty(prefix = "repocare.nightscout", name = "enabled", havingValue = "true")
public class NightscoutController {

    public static final String BASE_PATH = "/api/v1/devices/nightscout";

    private final NightscoutConnectionService connectionService;
    private final NightscoutSyncService syncService;

    public NightscoutController(NightscoutConnectionService connectionService, NightscoutSyncService syncService) {
        this.connectionService = connectionService;
        this.syncService = syncService;
    }

    @PostMapping("/connect")
    ResponseEntity<ApiResponse<StatusResponse>> connect(
            @AuthenticationPrincipal AuthenticatedFirebasePrincipal principal,
            @Valid @RequestBody ConnectRequest request
    ) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(ApiResponse.success("Nightscout connected.",
                        connectionService.connect(principal.uid(), request.siteUrl(), request.accessKey())));
    }

    @GetMapping("/status")
    ResponseEntity<ApiResponse<StatusResponse>> status(@AuthenticationPrincipal AuthenticatedFirebasePrincipal principal) {
        return ResponseEntity.ok(ApiResponse.success("Nightscout status retrieved successfully.",
                connectionService.status(principal.uid())));
    }

    @PostMapping("/sync")
    ResponseEntity<ApiResponse<SyncResponse>> sync(@AuthenticationPrincipal AuthenticatedFirebasePrincipal principal) {
        NightscoutSyncService.Outcome outcome = syncService.syncNow(principal.uid());
        SyncResponse response = new SyncResponse(outcome.result(), outcome.readings().sync(),
                outcome.treatments().sync(), outcome.unsupportedTreatments(), outcome.deletedAtSource(),
                connectionService.status(principal.uid()));
        return ResponseEntity.ok(ApiResponse.success("Nightscout synchronized.", response));
    }

    @DeleteMapping("/connection")
    ResponseEntity<ApiResponse<StatusResponse>> disconnect(
            @AuthenticationPrincipal AuthenticatedFirebasePrincipal principal
    ) {
        return ResponseEntity.ok(ApiResponse.success("Nightscout disconnected. Stored data was kept.",
                connectionService.disconnect(principal.uid())));
    }

    @GetMapping("/glucose")
    ResponseEntity<ApiResponse<GlucoseResponse>> glucose(
            @AuthenticationPrincipal AuthenticatedFirebasePrincipal principal,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to
    ) {
        return ResponseEntity.ok(ApiResponse.success("Nightscout glucose retrieved successfully.",
                connectionService.glucose(principal.uid(), instant(from), instant(to))));
    }

    @GetMapping("/coverage")
    ResponseEntity<ApiResponse<CoverageResponse>> coverage(
            @AuthenticationPrincipal AuthenticatedFirebasePrincipal principal
    ) {
        return ResponseEntity.ok(ApiResponse.success("Nightscout coverage retrieved successfully.",
                connectionService.coverage(principal.uid())));
    }

    @ExceptionHandler(NightscoutException.class)
    ResponseEntity<ApiResponse<Void>> handle(NightscoutException exception) {
        ResponseEntity.BodyBuilder response = ResponseEntity.status(exception.kind().status());
        if (exception.retryAfter() != null) {
            response.header(HttpHeaders.RETRY_AFTER, Long.toString(Math.max(1, exception.retryAfter().toSeconds())));
        }
        return response.body(ApiResponse.failure(exception.getMessage(),
                List.of(new ApiError("nightscout", exception.kind().name()))));
    }

    private static Instant instant(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Instant.parse(value.trim());
        } catch (DateTimeParseException invalid) {
            throw new NightscoutException(NightscoutException.Kind.INVALID_RANGE);
        }
    }
}
