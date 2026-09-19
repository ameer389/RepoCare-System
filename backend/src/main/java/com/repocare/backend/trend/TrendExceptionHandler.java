package com.repocare.backend.trend;

import com.repocare.backend.common.response.ApiError;
import com.repocare.backend.common.response.ApiResponse;
import java.util.List;
import org.springframework.core.convert.ConversionFailedException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice(assignableTypes = TrendController.class)
public class TrendExceptionHandler {

    @ExceptionHandler(TrendValidationException.class)
    ResponseEntity<ApiResponse<Void>> handleTrendValidation(TrendValidationException exception) {
        return ResponseEntity
                .status(HttpStatus.BAD_REQUEST)
                .body(ApiResponse.failure("Validation failed.", exception.getErrors()));
    }

    @ExceptionHandler({MethodArgumentTypeMismatchException.class, ConversionFailedException.class})
    ResponseEntity<ApiResponse<Void>> handleTypeMismatch(Exception exception) {
        String field = exception instanceof MethodArgumentTypeMismatchException mismatch
                ? mismatch.getName()
                : "query";
        String message = "limit".equals(field)
                ? "Limit must be a positive integer."
                : "Invalid date. Expected YYYY-MM-DD.";
        return ResponseEntity
                .status(HttpStatus.BAD_REQUEST)
                .body(ApiResponse.failure("Validation failed.", List.of(new ApiError(field, message))));
    }
}
