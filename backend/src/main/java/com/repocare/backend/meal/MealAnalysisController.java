package com.repocare.backend.meal;

import com.repocare.backend.ai.AiProviderException;
import com.repocare.backend.ai.meal.ImageRejectedByProviderException;
import com.repocare.backend.common.response.ApiError;
import com.repocare.backend.common.response.ApiResponse;
import com.repocare.backend.insight.InsightLanguage;
import com.repocare.backend.meal.dto.GetMealAnalysesResponse;
import com.repocare.backend.meal.dto.MealAnalysisResponse;
import com.repocare.backend.meal.dto.MealAnalysisStatus;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/meals")
@Profile("!test")
public class MealAnalysisController {

    private static final Logger LOGGER = LoggerFactory.getLogger(MealAnalysisController.class);

    private final MealAnalysisService service;

    public MealAnalysisController(MealAnalysisService service) {
        this.service = service;
    }

    @PostMapping(value = "/analyze", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ResponseEntity<ApiResponse<MealAnalysisResponse>> analyze(
            @AuthenticationPrincipal AuthenticatedFirebasePrincipal principal,
            @RequestParam(name = "image", required = false) List<MultipartFile> images,
            @RequestParam(required = false) String mealName,
            @RequestParam(required = false) String notes,
            @RequestHeader(name = HttpHeaders.ACCEPT_LANGUAGE, required = false) String acceptLanguage
    ) {
        MealAnalysisResponse meal = service.analyze(
                principal.uid(), images, mealName, notes, InsightLanguage.fromAcceptLanguage(acceptLanguage));
        if (meal.status() == MealAnalysisStatus.FAILED) {
            return ResponseEntity.unprocessableEntity()
                    .body(new ApiResponse<>(false, "Meal analysis failed.", meal, null, Instant.now()));
        }
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Meal analyzed successfully.", meal));
    }

    @GetMapping
    ApiResponse<GetMealAnalysesResponse> list(
            @AuthenticationPrincipal AuthenticatedFirebasePrincipal principal,
            @RequestHeader(name = HttpHeaders.ACCEPT_LANGUAGE, required = false) String acceptLanguage
    ) {
        return ApiResponse.success("Meal analyses retrieved successfully.",
                service.list(principal.uid(), InsightLanguage.fromAcceptLanguage(acceptLanguage)));
    }

    // Meal note text follows each request's Accept-Language; the stored notes themselves never change.
    @GetMapping("/{mealId}")
    ApiResponse<MealAnalysisResponse> get(
            @AuthenticationPrincipal AuthenticatedFirebasePrincipal principal, @PathVariable String mealId,
            @RequestHeader(name = HttpHeaders.ACCEPT_LANGUAGE, required = false) String acceptLanguage
    ) {
        return ApiResponse.success("Meal analysis retrieved successfully.",
                service.get(principal.uid(), mealId, InsightLanguage.fromAcceptLanguage(acceptLanguage)));
    }

    @DeleteMapping("/{mealId}")
    ApiResponse<Void> delete(
            @AuthenticationPrincipal AuthenticatedFirebasePrincipal principal, @PathVariable String mealId
    ) {
        service.delete(principal.uid(), mealId);
        return ApiResponse.success("Meal analysis deleted successfully.", null);
    }

    @ExceptionHandler(MealRequestException.class)
    ResponseEntity<ApiResponse<Void>> invalidMeal(MealRequestException exception) {
        LOGGER.warn("Meal request rejected: {} {}", exception.getClass().getSimpleName(), exception.status().name());
        return ResponseEntity.status(exception.status()).body(ApiResponse.failure(
                "Validation failed.", List.of(new ApiError(exception.field(), exception.getMessage()))));
    }

    @ExceptionHandler(MealRateLimitException.class)
    ResponseEntity<ApiResponse<Void>> rateLimited(MealRateLimitException exception) {
        LOGGER.warn("Meal request rejected: {} {}", exception.getClass().getSimpleName(),
                HttpStatus.TOO_MANY_REQUESTS.name());
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .header(HttpHeaders.RETRY_AFTER, Long.toString(exception.retryAfterSeconds()))
                .body(ApiResponse.failure("Meal analysis limit reached. Please try again later.", null));
    }

    // The provider rejected the image itself: the client's input, so 400 like an image we cannot decode (MA-3, MA-4).
    @ExceptionHandler(ImageRejectedByProviderException.class)
    ResponseEntity<ApiResponse<Void>> imageRejected(ImageRejectedByProviderException exception) {
        LOGGER.warn("Meal request rejected: {} {}", exception.getClass().getSimpleName(), HttpStatus.BAD_REQUEST.name());
        return ResponseEntity.badRequest().body(ApiResponse.failure(
                "Validation failed.", List.of(new ApiError("image", "Meal image could not be read."))));
    }

    @ExceptionHandler({AiProviderException.class, MealStorageException.class})
    ResponseEntity<ApiResponse<Void>> mealFailure(RuntimeException exception) {
        if (exception instanceof AiProviderException providerException) {
            LOGGER.warn("Meal analysis failed: {} {}", exception.getClass().getSimpleName(), providerException.reason());
            return ResponseEntity.internalServerError().body(
                    ApiResponse.failure("Unable to generate a response. Please try again later.", null));
        }
        LOGGER.warn("Meal storage operation failed: {}", exception.getClass().getSimpleName());
        return ResponseEntity.internalServerError().body(ApiResponse.failure("Unexpected server error.", null));
    }
}
