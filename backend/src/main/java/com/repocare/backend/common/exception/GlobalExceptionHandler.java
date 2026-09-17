package com.repocare.backend.common.exception;

import com.repocare.backend.ai.AiProviderException;
import com.repocare.backend.ai.embedding.EmbeddingProviderException;
import com.repocare.backend.aichat.AiChatValidationException;
import com.repocare.backend.common.response.ApiError;
import com.repocare.backend.common.response.ApiResponse;
import com.repocare.backend.firebase.FirestorePersistenceException;
import jakarta.validation.ConstraintViolationException;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.bind.MethodArgumentNotValidException;

@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(AiChatValidationException.class)
    ResponseEntity<ApiResponse<Void>> handleAiChatValidation(AiChatValidationException exception) {
        return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY)
                .body(ApiResponse.failure("Validation failed.", exception.getErrors()));
    }

    @ExceptionHandler({AiProviderException.class, EmbeddingProviderException.class})
    ResponseEntity<ApiResponse<Void>> handleAiGenerationFailure(RuntimeException exception) {
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ApiResponse.failure("Unable to generate a response. Please try again later.", null));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ApiResponse<Void>> handleMethodArgumentNotValid(MethodArgumentNotValidException exception) {
        List<ApiError> errors = exception.getBindingResult()
                .getFieldErrors()
                .stream()
                .map(this::toApiError)
                .toList();

        return ResponseEntity
                .status(HttpStatus.UNPROCESSABLE_ENTITY)
                .body(ApiResponse.failure("Validation failed.", errors));
    }

    @ExceptionHandler(ConstraintViolationException.class)
    ResponseEntity<ApiResponse<Void>> handleConstraintViolation(ConstraintViolationException exception) {
        List<ApiError> errors = exception.getConstraintViolations()
                .stream()
                .map(violation -> new ApiError(violation.getPropertyPath().toString(), violation.getMessage()))
                .toList();

        return ResponseEntity
                .status(HttpStatus.UNPROCESSABLE_ENTITY)
                .body(ApiResponse.failure("Validation failed.", errors));
    }

    @ExceptionHandler(FirestorePersistenceException.class)
    ResponseEntity<ApiResponse<Void>> handleFirestorePersistence(FirestorePersistenceException exception) {
        return ResponseEntity
                .status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ApiResponse.failure("Internal server error.", null));
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    ResponseEntity<ApiResponse<Void>> handleResourceNotFound(ResourceNotFoundException exception) {
        return ResponseEntity
                .status(HttpStatus.NOT_FOUND)
                .body(ApiResponse.failure(exception.getMessage(), null));
    }

    @ExceptionHandler(InvalidFilterException.class)
    ResponseEntity<ApiResponse<Void>> handleInvalidFilter(InvalidFilterException exception) {
        return ResponseEntity
                .status(HttpStatus.UNPROCESSABLE_ENTITY)
                .body(ApiResponse.failure("Validation failed.", exception.getErrors()));
    }

    private ApiError toApiError(FieldError fieldError) {
        return new ApiError(fieldError.getField(), fieldError.getDefaultMessage());
    }
}
