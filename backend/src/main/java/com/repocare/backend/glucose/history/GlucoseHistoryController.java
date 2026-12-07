package com.repocare.backend.glucose.history;

import com.repocare.backend.common.response.ApiError;
import com.repocare.backend.common.response.ApiResponse;
import com.repocare.backend.glucose.history.GlucoseHistoryDtos.HistoryResponse;
import com.repocare.backend.glucose.history.GlucoseHistoryDtos.SourcesResponse;
import com.repocare.backend.glucose.history.GlucoseHistoryService.InvalidRangeException;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Source-aware glucose read endpoints (shared/api-contracts/glucose.md). Read-only over the authenticated user's own
 * stored data, so they are available whichever providers are enabled.
 */
@RestController
@RequestMapping("/api/v1/glucose")
public class GlucoseHistoryController {

    private final GlucoseHistoryService service;

    public GlucoseHistoryController(GlucoseHistoryService service) {
        this.service = service;
    }

    @GetMapping("/sources")
    ResponseEntity<ApiResponse<SourcesResponse>> sources(
            @AuthenticationPrincipal AuthenticatedFirebasePrincipal principal
    ) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(ApiResponse.success("Glucose sources retrieved successfully.", service.sources(principal.uid())));
    }

    @GetMapping("/history")
    ResponseEntity<ApiResponse<HistoryResponse>> history(
            @AuthenticationPrincipal AuthenticatedFirebasePrincipal principal,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to
    ) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(ApiResponse.success("Glucose history retrieved successfully.",
                        service.history(principal.uid(), instant(from), instant(to))));
    }

    @ExceptionHandler(InvalidRangeException.class)
    ResponseEntity<ApiResponse<Void>> invalidRange(InvalidRangeException exception) {
        return ResponseEntity.badRequest().body(ApiResponse.failure(exception.getMessage(),
                List.of(new ApiError("glucose", "INVALID_RANGE"))));
    }

    private static Instant instant(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Instant.parse(value.trim());
        } catch (DateTimeParseException invalid) {
            throw new InvalidRangeException();
        }
    }
}
