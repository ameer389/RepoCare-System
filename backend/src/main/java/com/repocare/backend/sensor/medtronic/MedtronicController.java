package com.repocare.backend.sensor.medtronic;

import com.repocare.backend.common.response.ApiResponse;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import com.repocare.backend.sensor.medtronic.capture.MedtronicEmulatorCapture;
import com.repocare.backend.sensor.medtronic.dto.ConnectMedtronicRequest;
import com.repocare.backend.sensor.medtronic.dto.ConnectMedtronicResponse;
import com.repocare.backend.sensor.medtronic.dto.MedtronicGlucoseResponses.GlucoseHistoryResponse;
import com.repocare.backend.sensor.medtronic.dto.MedtronicGlucoseResponses.LatestGlucoseResponse;
import com.repocare.backend.sensor.medtronic.dto.MedtronicGlucoseResponses.MedtronicSyncResponse;
import com.repocare.backend.sensor.medtronic.dto.MedtronicStatusResponse;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.beans.factory.ObjectProvider;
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
    private final MedtronicGlucoseService glucoseService;
    // Present only in a local emulator demo (both feature flags on); absent everywhere else.
    private final ObjectProvider<MedtronicEmulatorCapture> emulatorCapture;

    public MedtronicController(MedtronicOAuthService oauthService, MedtronicConnectionService connectionService,
            MedtronicGlucoseService glucoseService, ObjectProvider<MedtronicEmulatorCapture> emulatorCapture) {
        this.oauthService = oauthService;
        this.connectionService = connectionService;
        this.glucoseService = glucoseService;
        this.emulatorCapture = emulatorCapture;
    }

    /** Fetches recent CareLink readings and merges them into stored history. Throttled per user (429). */
    @PostMapping("/sync")
    ResponseEntity<ApiResponse<MedtronicSyncResponse>> sync(
            @AuthenticationPrincipal AuthenticatedFirebasePrincipal principal
    ) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.success("Medtronic synchronized.", glucoseService.sync(principal.uid())));
    }

    /** Newest stored reading. Readable after disconnect: history is kept. */
    @GetMapping("/glucose/latest")
    ResponseEntity<ApiResponse<LatestGlucoseResponse>> latestGlucose(
            @AuthenticationPrincipal AuthenticatedFirebasePrincipal principal
    ) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.success("Latest Medtronic glucose retrieved successfully.",
                        glucoseService.latest(principal.uid())));
    }

    /** Stored readings and statistics for {@code period} = 3h, 6h, 12h or 24h (default 24h). */
    @GetMapping("/glucose")
    ResponseEntity<ApiResponse<GlucoseHistoryResponse>> glucoseHistory(
            @AuthenticationPrincipal AuthenticatedFirebasePrincipal principal,
            @RequestParam(required = false) String period
    ) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.success("Medtronic glucose history retrieved successfully.",
                        glucoseService.history(principal.uid(), period)));
    }

    /** Starts a connection or reconnect. The existing connection is unchanged until completion succeeds. */
    @PostMapping("/connect")
    ResponseEntity<ApiResponse<ConnectMedtronicResponse>> connect(
            @AuthenticationPrincipal AuthenticatedFirebasePrincipal principal,
            @Valid @RequestBody ConnectMedtronicRequest request
    ) {
        ConnectMedtronicResponse started = oauthService.startAuthorization(principal.uid(), request);
        // Local emulator demo only: watch for this user's sign-in redirect and complete it server-side.
        emulatorCapture.ifAvailable(capture ->
                capture.begin(principal.uid(), started.authorizationUrl(), started.expiresAt()));
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.success("Medtronic authorization started.", started));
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
