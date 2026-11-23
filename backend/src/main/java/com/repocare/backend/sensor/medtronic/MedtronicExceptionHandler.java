package com.repocare.backend.sensor.medtronic;

import com.repocare.backend.common.response.ApiError;
import com.repocare.backend.common.response.ApiResponse;
import com.repocare.backend.sensor.medtronic.bridge.CareLinkBridgeException;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Maps Medtronic failures to safe client responses for the Medtronic controllers only. Responses carry a short reason
 * code at most — never bridge bodies, tokens, codes, states or usernames.
 */
@RestControllerAdvice(assignableTypes = {MedtronicController.class, MedtronicManualCompletionController.class})
@Order(Ordered.HIGHEST_PRECEDENCE)
@ConditionalOnProperty(prefix = "repocare.medtronic", name = "enabled", havingValue = "true")
class MedtronicExceptionHandler {

    private static final Logger LOGGER = LoggerFactory.getLogger(MedtronicExceptionHandler.class);

    @ExceptionHandler(MedtronicAuthorizationException.class)
    ResponseEntity<ApiResponse<Void>> handleAuthorization(MedtronicAuthorizationException exception) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(ApiResponse.failure(exception.getMessage(),
                        List.of(new ApiError("medtronic", exception.reason()))));
    }

    @ExceptionHandler(MedtronicAccountBindingException.class)
    ResponseEntity<ApiResponse<Void>> handleAccountBinding(MedtronicAccountBindingException exception) {
        return ResponseEntity.status(exception.status())
                .body(ApiResponse.failure(exception.getMessage(),
                        List.of(new ApiError("medtronic", exception.reason()))));
    }

    @ExceptionHandler(MedtronicThrottledException.class)
    ResponseEntity<ApiResponse<Void>> handleThrottled(MedtronicThrottledException exception) {
        long seconds = Math.max(1, (exception.retryAfter().toMillis() + 999) / 1000);
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .header(org.springframework.http.HttpHeaders.RETRY_AFTER, Long.toString(seconds))
                .body(ApiResponse.failure(exception.getMessage(), null));
    }

    @ExceptionHandler(MedtronicConflictException.class)
    ResponseEntity<ApiResponse<Void>> handleConflict(MedtronicConflictException exception) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(ApiResponse.failure(exception.getMessage(),
                        List.of(new ApiError("medtronic", exception.reason()))));
    }

    @ExceptionHandler(CareLinkBridgeException.class)
    ResponseEntity<ApiResponse<Void>> handleBridge(CareLinkBridgeException exception) {
        if (exception.requiresReauth()) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(ApiResponse.failure("Medtronic needs to be reconnected.",
                            List.of(new ApiError("medtronic", "NEEDS_REAUTH"))));
        }
        if (exception.kind() == CareLinkBridgeException.Kind.BRIDGE_AUTH_REJECTED
                || exception.kind() == CareLinkBridgeException.Kind.BAD_REQUEST) {
            // Our configuration or our request is wrong — not the user's fault and not CareLink's.
            LOGGER.error("Medtronic bridge rejected the backend: kind={} code={}", exception.kind(), exception.code());
        }
        HttpStatus status = exception.kind() == CareLinkBridgeException.Kind.UNAVAILABLE
                ? HttpStatus.SERVICE_UNAVAILABLE
                : HttpStatus.BAD_GATEWAY;
        return ResponseEntity.status(status)
                .body(ApiResponse.failure("Medtronic is temporarily unavailable. Please try again later.", null));
    }
}
