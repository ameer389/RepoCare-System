package com.repocare.backend.sensor.medtronic;

import com.repocare.backend.common.response.ApiResponse;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import com.repocare.backend.sensor.medtronic.dto.CompleteMedtronicAuthorizationRequest;
import com.repocare.backend.sensor.medtronic.dto.MedtronicStatusResponse;
import jakarta.validation.Valid;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * LOCAL DEMO / DEVELOPMENT ONLY. Exists only when both {@code repocare.medtronic.enabled} and
 * {@code repocare.medtronic.manual-completion-enabled} are {@code true} (the latter defaults to {@code false}).
 *
 * <p>CareLink redirects to Medtronic's native scheme, which no RepoCare end-user client can capture, so a production
 * deployment has no legitimate caller for this route. It is still not an open code sink: it requires a Firebase ID
 * token, the state must be one this same uid started (unexpired, single-use), and the code is exchanged with the PKCE
 * verifier only the backend holds. Milestone 6 replaces it with the server-side emulator capture, which calls
 * {@link MedtronicOAuthService#completeAuthorization} directly.
 */
@RestController
@RequestMapping(MedtronicController.BASE_PATH)
@ConditionalOnProperty(prefix = "repocare.medtronic", name = {"enabled", "manual-completion-enabled"},
        havingValue = "true")
public class MedtronicManualCompletionController {

    private final MedtronicOAuthService oauthService;
    private final MedtronicConnectionService connectionService;

    public MedtronicManualCompletionController(
            MedtronicOAuthService oauthService,
            MedtronicConnectionService connectionService
    ) {
        this.oauthService = oauthService;
        this.connectionService = connectionService;
    }

    @PostMapping("/connect/complete")
    ResponseEntity<ApiResponse<MedtronicStatusResponse>> complete(
            @AuthenticationPrincipal AuthenticatedFirebasePrincipal principal,
            @Valid @RequestBody CompleteMedtronicAuthorizationRequest request
    ) {
        oauthService.completeAuthorization(principal.uid(), request.state(), request.code());
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.success("Medtronic connected.", connectionService.status(principal.uid())));
    }
}
