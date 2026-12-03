package com.repocare.backend.glucose.meals;

import com.repocare.backend.common.response.ApiError;
import com.repocare.backend.common.response.ApiResponse;
import com.repocare.backend.glucose.meals.MealDtos.ComparisonResponse;
import com.repocare.backend.glucose.meals.MealDtos.ContextRequest;
import com.repocare.backend.glucose.meals.MealDtos.CreateLogRequest;
import com.repocare.backend.glucose.meals.MealDtos.CreateMealRequest;
import com.repocare.backend.glucose.meals.MealDtos.CreatedLogResponse;
import com.repocare.backend.glucose.meals.MealDtos.DecisionRequest;
import com.repocare.backend.glucose.meals.MealDtos.LinkRequest;
import com.repocare.backend.glucose.meals.MealDtos.LogView;
import com.repocare.backend.glucose.meals.MealDtos.LogsResponse;
import com.repocare.backend.glucose.meals.MealDtos.MealView;
import com.repocare.backend.glucose.meals.MealDtos.MealsResponse;
import com.repocare.backend.glucose.meals.MealDtos.PreferencesRequest;
import com.repocare.backend.glucose.meals.MealDtos.PreferencesResponse;
import com.repocare.backend.glucose.meals.MealDtos.PromptsResponse;
import com.repocare.backend.glucose.meals.MealDtos.ResponseView;
import com.repocare.backend.glucose.meals.MealDtos.UpdateLogRequest;
import com.repocare.backend.glucose.meals.MealDtos.UpdateMealRequest;
import com.repocare.backend.glucose.meals.MealIntelligenceService.MealRequestException;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Meal intelligence endpoints (shared/api-contracts/glucose-meals.md). Every operation uses the uid of the Firebase
 * token only; a uid in the request is never read. Registered only when {@code repocare.glucose.meals.enabled=true}.
 */
@RestController
@RequestMapping("/api/v1/glucose/meals")
@ConditionalOnProperty(prefix = "repocare.glucose.meals", name = "enabled", havingValue = "true")
public class MealController {

    private final MealIntelligenceService service;

    public MealController(MealIntelligenceService service) {
        this.service = service;
    }

    // ---- library

    @GetMapping
    ResponseEntity<ApiResponse<MealsResponse>> meals(@AuthenticationPrincipal AuthenticatedFirebasePrincipal user) {
        return ok("Meals retrieved successfully.", service.meals(user.uid()));
    }

    @PostMapping
    ResponseEntity<ApiResponse<MealView>> createMeal(@AuthenticationPrincipal AuthenticatedFirebasePrincipal user,
            @RequestBody CreateMealRequest request) {
        return status(HttpStatus.CREATED, "Meal created.", service.createMeal(user.uid(), request.name()));
    }

    @PatchMapping("/{mealId}")
    ResponseEntity<ApiResponse<MealView>> updateMeal(@AuthenticationPrincipal AuthenticatedFirebasePrincipal user,
            @PathVariable String mealId, @RequestBody UpdateMealRequest request) {
        return ok("Meal updated.", service.updateMeal(user.uid(), mealId, request));
    }

    @GetMapping("/{mealId}/comparison")
    ResponseEntity<ApiResponse<ComparisonResponse>> comparison(
            @AuthenticationPrincipal AuthenticatedFirebasePrincipal user, @PathVariable String mealId,
            @RequestParam(required = false) String referenceLogId) {
        return ok("Meal comparison computed.", service.comparison(user.uid(), mealId, referenceLogId));
    }

    // ---- logs

    @GetMapping("/logs")
    ResponseEntity<ApiResponse<LogsResponse>> logs(@AuthenticationPrincipal AuthenticatedFirebasePrincipal user,
            @RequestParam(required = false) String from, @RequestParam(required = false) String to) {
        return ok("Meal logs retrieved successfully.", service.logs(user.uid(), instant(from), instant(to)));
    }

    @PostMapping("/logs")
    ResponseEntity<ApiResponse<CreatedLogResponse>> createLog(
            @AuthenticationPrincipal AuthenticatedFirebasePrincipal user, @RequestBody CreateLogRequest request) {
        CreatedLogResponse created = service.createLog(user.uid(), request);
        return status(created.replayed() ? HttpStatus.OK : HttpStatus.CREATED, "Meal logged.", created);
    }

    @PatchMapping("/logs/{logId}")
    ResponseEntity<ApiResponse<LogView>> updateLog(@AuthenticationPrincipal AuthenticatedFirebasePrincipal user,
            @PathVariable String logId, @RequestBody UpdateLogRequest request) {
        return ok("Meal log updated.", service.updateLog(user.uid(), logId, request));
    }

    @DeleteMapping("/logs/{logId}")
    ResponseEntity<ApiResponse<Void>> deleteLog(@AuthenticationPrincipal AuthenticatedFirebasePrincipal user,
            @PathVariable String logId) {
        service.deleteLog(user.uid(), logId);
        return ok("Meal log removed.", null);
    }

    @GetMapping("/logs/{logId}/response")
    ResponseEntity<ApiResponse<ResponseView>> response(@AuthenticationPrincipal AuthenticatedFirebasePrincipal user,
            @PathVariable String logId) {
        return ok("Meal response computed.", service.response(user.uid(), logId));
    }

    @PutMapping("/logs/{logId}/context")
    ResponseEntity<ApiResponse<LogView>> context(@AuthenticationPrincipal AuthenticatedFirebasePrincipal user,
            @PathVariable String logId, @RequestBody ContextRequest request) {
        return ok("Meal context saved.", service.setContext(user.uid(), logId, request));
    }

    @PostMapping("/logs/{logId}/question/skip")
    ResponseEntity<ApiResponse<LogView>> skip(@AuthenticationPrincipal AuthenticatedFirebasePrincipal user,
            @PathVariable String logId) {
        return ok("Question closed.", service.skipQuestion(user.uid(), logId));
    }

    // ---- prompts and preferences

    @GetMapping("/prompts")
    ResponseEntity<ApiResponse<PromptsResponse>> prompts(
            @AuthenticationPrincipal AuthenticatedFirebasePrincipal user) {
        return ok("Meal prompts retrieved successfully.", service.prompts(user.uid()));
    }

    @PostMapping("/suggestions/{token}/decision")
    ResponseEntity<ApiResponse<Void>> decide(@AuthenticationPrincipal AuthenticatedFirebasePrincipal user,
            @PathVariable String token, @RequestBody DecisionRequest request) {
        service.decide(user.uid(), token, request.decision());
        return ok("Suggestion decision saved.", null);
    }

    @PostMapping("/suggestions/{token}/link")
    ResponseEntity<ApiResponse<LogView>> link(@AuthenticationPrincipal AuthenticatedFirebasePrincipal user,
            @PathVariable String token, @RequestBody LinkRequest request) {
        return ok("Suggestion linked.", service.link(user.uid(), token, request.logId()));
    }

    @GetMapping("/preferences")
    ResponseEntity<ApiResponse<PreferencesResponse>> preferences(
            @AuthenticationPrincipal AuthenticatedFirebasePrincipal user) {
        return ok("Meal preferences retrieved successfully.", service.preferences(user.uid()));
    }

    @PutMapping("/preferences")
    ResponseEntity<ApiResponse<PreferencesResponse>> savePreferences(
            @AuthenticationPrincipal AuthenticatedFirebasePrincipal user, @RequestBody PreferencesRequest request) {
        return ok("Meal preferences saved.", service.savePreferences(user.uid(), request.promptsEnabled()));
    }

    // ---- errors: a code only; never names, notes, times or values

    @ExceptionHandler(MealRequestException.class)
    ResponseEntity<ApiResponse<Void>> rejected(MealRequestException exception) {
        List<ApiError> errors = new ArrayList<>();
        errors.add(new ApiError("meals", exception.code()));
        if (exception.detail() != null) {
            errors.add(new ApiError("existingId", exception.detail()));
        }
        return ResponseEntity.status(exception.status()).cacheControl(CacheControl.noStore())
                .body(ApiResponse.failure(exception.getMessage(), errors));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<ApiResponse<Void>> unreadable(HttpMessageNotReadableException exception) {
        return ResponseEntity.badRequest().cacheControl(CacheControl.noStore())
                .body(ApiResponse.failure("The meal request was not accepted.",
                        List.of(new ApiError("meals", "INVALID_BODY"))));
    }

    private static <T> ResponseEntity<ApiResponse<T>> ok(String message, T body) {
        return status(HttpStatus.OK, message, body);
    }

    private static <T> ResponseEntity<ApiResponse<T>> status(HttpStatus status, String message, T body) {
        return ResponseEntity.status(status).cacheControl(CacheControl.noStore())
                .body(ApiResponse.success(message, body));
    }

    private static Instant instant(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Instant.parse(value.trim());
        } catch (DateTimeParseException invalid) {
            throw new MealRequestException(400, "INVALID_RANGE");
        }
    }
}
