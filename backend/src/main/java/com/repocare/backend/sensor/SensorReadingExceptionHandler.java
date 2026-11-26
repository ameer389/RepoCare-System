package com.repocare.backend.sensor;

import com.repocare.backend.common.response.ApiError;
import com.repocare.backend.common.response.ApiResponse;
import java.util.List;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.core.convert.ConversionFailedException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/**
 * A malformed {@code from}, {@code to} or {@code limit} on the Sensor Readings endpoints is an invalid filter value:
 * {@code 422} with the parameter name, as {@code shared/api-contracts/sensor-readings.md} lists (SD-4). The parameter
 * value is never echoed.
 */
@RestControllerAdvice(assignableTypes = SensorReadingController.class)
@Order(Ordered.HIGHEST_PRECEDENCE)
public class SensorReadingExceptionHandler {

    @ExceptionHandler({MethodArgumentTypeMismatchException.class, ConversionFailedException.class})
    ResponseEntity<ApiResponse<Void>> handleTypeMismatch(Exception exception) {
        String field = exception instanceof MethodArgumentTypeMismatchException mismatch
                ? mismatch.getName()
                : "query";
        String message = "limit".equals(field)
                ? "Limit must be between 1 and 200."
                : "Invalid timestamp. Expected an ISO-8601 date-time.";
        return ResponseEntity
                .status(HttpStatus.UNPROCESSABLE_ENTITY)
                .body(ApiResponse.failure("Validation failed.", List.of(new ApiError(field, message))));
    }
}
