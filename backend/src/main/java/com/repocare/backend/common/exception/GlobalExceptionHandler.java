package com.repocare.backend.common.exception;

import com.repocare.backend.ai.AiProviderException;
import com.repocare.backend.ai.AnthropicProviderException;
import com.repocare.backend.ai.embedding.EmbeddingProviderException;
import com.repocare.backend.aichat.AiChatValidationException;
import com.repocare.backend.alert.InvalidAlertStatusTransitionException;
import com.repocare.backend.common.response.ApiError;
import com.repocare.backend.common.response.ApiResponse;
import com.repocare.backend.device.DeviceAlreadyRegisteredException;
import com.repocare.backend.firebase.FirestorePersistenceException;
import com.repocare.backend.notification.NotificationRegistrationValidationException;
import com.repocare.backend.report.MedicalReportPayloadTooLargeException;
import com.repocare.backend.report.MedicalReportUnprocessableException;
import com.repocare.backend.report.MedicalReportValidationException;
import com.repocare.backend.report.ReportFileStorageException;
import com.repocare.backend.report.ReportProcessingDispatchException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger LOGGER = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(AiChatValidationException.class)
    ResponseEntity<ApiResponse<Void>> handleAiChatValidation(AiChatValidationException exception) {
        logClientError(HttpStatus.UNPROCESSABLE_ENTITY, exception);
        return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY)
                .body(ApiResponse.failure("Validation failed.", exception.getErrors()));
    }

    @ExceptionHandler({AiProviderException.class, EmbeddingProviderException.class})
    ResponseEntity<ApiResponse<Void>> handleAiGenerationFailure(RuntimeException exception) {
        logAiFailure(exception);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ApiResponse.failure("Unable to generate a response. Please try again later.", null));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ApiResponse<Void>> handleMethodArgumentNotValid(MethodArgumentNotValidException exception) {
        logClientError(HttpStatus.UNPROCESSABLE_ENTITY, exception);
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
        logClientError(HttpStatus.UNPROCESSABLE_ENTITY, exception);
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
        logServerError(HttpStatus.INTERNAL_SERVER_ERROR, exception);
        return ResponseEntity
                .status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ApiResponse.failure("Unexpected server error.", null));
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    ResponseEntity<ApiResponse<Void>> handleResourceNotFound(ResourceNotFoundException exception) {
        logClientError(HttpStatus.NOT_FOUND, exception);
        return ResponseEntity
                .status(HttpStatus.NOT_FOUND)
                .body(ApiResponse.failure(exception.getMessage(), null));
    }

    @ExceptionHandler(DeviceAlreadyRegisteredException.class)
    ResponseEntity<ApiResponse<Void>> handleDeviceAlreadyRegistered(DeviceAlreadyRegisteredException exception) {
        logClientError(HttpStatus.CONFLICT, exception);
        return ResponseEntity
                .status(HttpStatus.CONFLICT)
                .body(ApiResponse.failure(exception.getMessage(), null));
    }

    @ExceptionHandler(InvalidFilterException.class)
    ResponseEntity<ApiResponse<Void>> handleInvalidFilter(InvalidFilterException exception) {
        logClientError(HttpStatus.UNPROCESSABLE_ENTITY, exception);
        return ResponseEntity
                .status(HttpStatus.UNPROCESSABLE_ENTITY)
                .body(ApiResponse.failure("Validation failed.", exception.getErrors()));
    }

    @ExceptionHandler(NotificationRegistrationValidationException.class)
    ResponseEntity<ApiResponse<Void>> handleNotificationRegistrationValidation(
            NotificationRegistrationValidationException exception
    ) {
        logClientError(HttpStatus.UNPROCESSABLE_ENTITY, exception);
        return ResponseEntity
                .status(HttpStatus.UNPROCESSABLE_ENTITY)
                .body(ApiResponse.failure("Validation failed.",
                        List.of(new ApiError(exception.field(), exception.getMessage()))));
    }

    @ExceptionHandler(InvalidAlertStatusTransitionException.class)
    ResponseEntity<ApiResponse<Void>> handleInvalidAlertStatusTransition(InvalidAlertStatusTransitionException exception) {
        logClientError(HttpStatus.BAD_REQUEST, exception);
        return ResponseEntity
                .status(HttpStatus.BAD_REQUEST)
                .body(ApiResponse.failure("Validation failed.", exception.getErrors()));
    }

    @ExceptionHandler(MedicalReportValidationException.class)
    ResponseEntity<ApiResponse<Void>> handleMedicalReportValidation(MedicalReportValidationException exception) {
        logClientError(HttpStatus.BAD_REQUEST, exception);
        return ResponseEntity
                .status(HttpStatus.BAD_REQUEST)
                .body(ApiResponse.failure("Validation failed.", exception.getErrors()));
    }

    @ExceptionHandler({MedicalReportPayloadTooLargeException.class, MaxUploadSizeExceededException.class})
    ResponseEntity<ApiResponse<Void>> handlePayloadTooLarge(Exception exception, HttpServletRequest request) {
        logClientError(HttpStatus.PAYLOAD_TOO_LARGE, exception);
        if (exception instanceof MaxUploadSizeExceededException && isMealAnalyze(request)) {
            // Same body as the service's own 5 MiB check, so the meal client sees one 413 shape (MA-8).
            return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE).body(ApiResponse.failure("Validation failed.",
                    List.of(new ApiError("image", "Meal image exceeds 5 MiB."))));
        }
        if (exception instanceof MaxUploadSizeExceededException && isCareLinkCsvImport(request)) {
            // Same code as the import's own size check, so the client sees one 413 shape.
            return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE).body(ApiResponse.failure(
                    "The file is larger than RepoCare accepts.",
                    List.of(new ApiError("carelinkCsv", "FILE_TOO_LARGE"))));
        }
        return ResponseEntity
                .status(HttpStatus.PAYLOAD_TOO_LARGE)
                .body(ApiResponse.failure("Uploaded file exceeds the maximum allowed size.", null));
    }

    /**
     * Unreadable JSON (syntax error or a wrong-type value). Jackson's message quotes the rejected value, e.g. a weight
     * or a sensor reading, so only the class name and the request path are logged (CC-1). Same 400 body as the error
     * dispatch gave before this handler existed.
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<ApiResponse<Void>> handleUnreadableBody(
            HttpMessageNotReadableException exception, HttpServletRequest request
    ) {
        LOGGER.warn("Request rejected with 400: {} path={}", exception.getClass().getName(), request.getRequestURI());
        return ResponseEntity.badRequest().body(ApiResponse.failure("Bad request.", null));
    }

    @ExceptionHandler(MedicalReportUnprocessableException.class)
    ResponseEntity<ApiResponse<Void>> handleMedicalReportUnprocessable(MedicalReportUnprocessableException exception) {
        logClientError(HttpStatus.UNPROCESSABLE_ENTITY, exception);
        return ResponseEntity
                .status(HttpStatus.UNPROCESSABLE_ENTITY)
                .body(ApiResponse.failure("Validation failed.", exception.getErrors()));
    }

    @ExceptionHandler(MultipartException.class)
    ResponseEntity<ApiResponse<Void>> handleMalformedUpload(
            MultipartException exception, HttpServletRequest request
    ) {
        if (!"POST".equals(request.getMethod())) {
            throw exception;
        }
        String path = request.getRequestURI();
        String contextPath = request.getContextPath();
        if (isMealAnalyze(request)) {
            logClientError(HttpStatus.BAD_REQUEST, exception);
            return ResponseEntity.badRequest().body(ApiResponse.failure("Validation failed.",
                    List.of(new ApiError("image", "Meal upload could not be read."))));
        }
        if (isCareLinkCsvImport(request)) {
            logClientError(HttpStatus.BAD_REQUEST, exception);
            return ResponseEntity.badRequest().body(ApiResponse.failure("The upload could not be read.",
                    List.of(new ApiError("carelinkCsv", "MALFORMED_CSV"))));
        }
        if (path.equals(contextPath + "/api/v1/reports")) {
            logClientError(HttpStatus.BAD_REQUEST, exception);
            return ResponseEntity.badRequest().body(ApiResponse.failure("Validation failed.",
                    List.of(new ApiError("file", "Report upload could not be read."))));
        }
        throw exception;
    }

    @ExceptionHandler(ReportFileStorageException.class)
    ResponseEntity<ApiResponse<Void>> handleReportFileStorage(ReportFileStorageException exception) {
        logServerError(HttpStatus.INTERNAL_SERVER_ERROR, exception);
        return ResponseEntity
                .status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ApiResponse.failure("Unexpected server error.", null));
    }

    /**
     * The medical-report executor queue is full (upload or retry). The service has already rolled the upload back or put
     * the retried report back to FAILED, so the client only needs to try again later.
     */
    @ExceptionHandler(ReportProcessingDispatchException.class)
    ResponseEntity<ApiResponse<Void>> handleReportProcessingBusy(ReportProcessingDispatchException exception) {
        logClientError(HttpStatus.SERVICE_UNAVAILABLE, exception);
        return ResponseEntity
                .status(HttpStatus.SERVICE_UNAVAILABLE)
                .header(HttpHeaders.RETRY_AFTER, Long.toString(exception.retryAfterSeconds()))
                .body(ApiResponse.failure("Report processing is busy. Please try again shortly.", null));
    }

    private boolean isMealAnalyze(HttpServletRequest request) {
        return "POST".equals(request.getMethod())
                && request.getRequestURI().equals(request.getContextPath() + "/api/v1/meals/analyze");
    }

    private boolean isCareLinkCsvImport(HttpServletRequest request) {
        return "POST".equals(request.getMethod()) && request.getRequestURI()
                .equals(request.getContextPath() + "/api/v1/glucose/imports/carelink-csv");
    }

    // Class name only: messages of validation exceptions can carry rejected user input.
    private void logClientError(HttpStatus status, Exception exception) {
        LOGGER.warn("Request rejected with {}: {}", status.value(), exception.getClass().getName());
    }

    private void logServerError(HttpStatus status, Exception exception) {
        LOGGER.error("Request failed with {}: {}", status.value(), exception.getClass().getName(), exception);
    }

    // No stack trace: AI exception causes (transport errors, prompt serialization) can carry text we do not control.
    private void logAiFailure(RuntimeException exception) {
        Throwable cause = exception.getCause();
        String causeType = cause == null ? null : cause.getClass().getName();
        if (exception instanceof AnthropicProviderException anthropic) {
            LOGGER.error("Request failed with 500: {} reason={} httpStatus={} providerErrorType={} "
                            + "transportFailure={} attempts={} cause={}",
                    anthropic.getClass().getName(), anthropic.reason(), anthropic.httpStatus(),
                    anthropic.providerErrorType(), anthropic.transportFailureType(), anthropic.attemptCount(),
                    causeType);
        } else if (exception instanceof AiProviderException aiProvider) {
            LOGGER.error("Request failed with 500: {} reason={} cause={}",
                    aiProvider.getClass().getName(), aiProvider.reason(), causeType);
        } else if (exception instanceof EmbeddingProviderException embedding) {
            LOGGER.error("Request failed with 500: {} reason={} cause={}",
                    embedding.getClass().getName(), embedding.reason(), causeType);
        } else {
            LOGGER.error("Request failed with 500: {} cause={}", exception.getClass().getName(), causeType);
        }
    }

    private ApiError toApiError(FieldError fieldError) {
        return new ApiError(fieldError.getField(), fieldError.getDefaultMessage());
    }
}
