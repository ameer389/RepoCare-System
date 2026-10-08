package com.repocare.backend.common.exception;

import com.repocare.backend.common.response.ApiResponse;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Locale;
import org.springframework.boot.web.servlet.error.ErrorController;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Renders container error dispatches (unhandled exceptions, unknown paths, unsupported methods) with the standard
 * response body, replacing Spring Boot's default error JSON. Preserves the status; never exposes the exception,
 * its message, or the request path. Not logged here: RequestLoggingFilter already logged the original request.
 */
@RestController
public class RepoCareErrorController implements ErrorController {

    static final String SERVER_ERROR_MESSAGE = "Unexpected server error.";
    static final String NOT_FOUND_MESSAGE = "Resource not found.";

    // No "produces": the preset JSON content type is always used, whatever the client's Accept header says.
    @RequestMapping("${server.error.path:${error.path:/error}}")
    ResponseEntity<ApiResponse<Void>> handleError(HttpServletRequest request) {
        HttpStatus status = resolveStatus(request.getAttribute(RequestDispatcher.ERROR_STATUS_CODE));
        return ResponseEntity.status(status)
                .contentType(MediaType.APPLICATION_JSON)
                .body(ApiResponse.failure(messageFor(status), null));
    }

    private HttpStatus resolveStatus(Object statusAttribute) {
        if (statusAttribute instanceof Integer code) {
            HttpStatus status = HttpStatus.resolve(code);
            if (status != null && status.isError()) {
                return status;
            }
        }
        return HttpStatus.INTERNAL_SERVER_ERROR;
    }

    private String messageFor(HttpStatus status) {
        if (status.is5xxServerError()) {
            return SERVER_ERROR_MESSAGE;
        }
        if (status == HttpStatus.NOT_FOUND) {
            return NOT_FOUND_MESSAGE;
        }
        String phrase = status.getReasonPhrase().toLowerCase(Locale.ROOT);
        return Character.toUpperCase(phrase.charAt(0)) + phrase.substring(1) + ".";
    }
}
