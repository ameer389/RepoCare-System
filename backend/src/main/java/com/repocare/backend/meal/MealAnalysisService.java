package com.repocare.backend.meal;

import com.repocare.backend.ai.VisionProvider;
import com.repocare.backend.ai.meal.MealAiAnalyzer;
import com.repocare.backend.ai.meal.MealAiResult;
import com.repocare.backend.ai.meal.ReviewedMealAiAnalyzer;
import com.repocare.backend.common.exception.ResourceNotFoundException;
import com.repocare.backend.insight.InsightLanguage;
import com.repocare.backend.meal.dto.GetMealAnalysesResponse;
import com.repocare.backend.meal.dto.MealAnalysisResponse;
import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
@Profile("!test")
public class MealAnalysisService {

    private static final Logger LOGGER = LoggerFactory.getLogger(MealAnalysisService.class);
    private static final long MAX_IMAGE_BYTES = 5L * 1024 * 1024;

    private final MealStore store;
    private final MealAiAnalyzer analyzer;
    private final ReviewedMealAiAnalyzer reviewedAnalyzer;
    private final MealImagePreparer imagePreparer;
    private final MealAnalysisRateLimiter rateLimiter;
    private final boolean reviewEnabled;

    MealAnalysisService(
            MealStore store,
            VisionProvider provider,
            MealImagePreparer imagePreparer,
            MealAnalysisRateLimiter rateLimiter,
            @Value("${MEAL_AI_REVIEW_ENABLED:false}") boolean reviewEnabled
    ) {
        this.store = store;
        this.analyzer = new MealAiAnalyzer(provider);
        this.reviewedAnalyzer = new ReviewedMealAiAnalyzer(provider);
        this.imagePreparer = imagePreparer;
        this.rateLimiter = rateLimiter;
        this.reviewEnabled = reviewEnabled;
    }

    MealAnalysisResponse analyze(
            String uid, List<MultipartFile> images, String mealName, String notes, InsightLanguage language
    ) {
        validateLength(mealName, "mealName", 200);
        validateLength(notes, "notes", 2000);
        if (images == null || images.size() != 1 || images.get(0).isEmpty()) {
            throw new MealRequestException(HttpStatus.BAD_REQUEST, "image", "Exactly one meal image is required.");
        }
        MultipartFile image = images.get(0);
        byte[] bytes = readImage(image);
        String mediaType = detectMediaType(bytes);
        // Decoded and downscaled before the limit check: an unreadable image is a 400 and is not counted (MA-3).
        MealImagePreparer.PreparedImage prepared = imagePreparer.prepare(bytes, mediaType);
        rateLimiter.acquire(uid);

        boolean arabicSummary = language == InsightLanguage.ARABIC;
        MealAiResult result = reviewEnabled
                ? reviewedAnalyzer.analyze(prepared.bytes(), prepared.mediaType(), mealName, notes, arabicSummary)
                : analyzer.analyze(prepared.bytes(), prepared.mediaType(), mealName, notes, arabicSummary);

        String mealId = UUID.randomUUID().toString();
        String imagePath = "users/%s/meal-images/%s/original".formatted(uid, mealId);
        Instant now = Instant.now();
        MealAnalysisResponse meal = new MealAnalysisResponse(mealId, mealName, result.status(),
                result.detectedFoods(), result.estimatedCalories(), result.nutritionSummary(),
                result.riskLevel(), now, now);

        try {
            store.storeImage(imagePath, bytes, mediaType);
        } catch (RuntimeException failure) {
            LOGGER.warn("Meal image upload failed mealId={}: {}", mealId, failure.getClass().getName());
            throw failure;
        }
        try {
            store.save(uid, imagePath, meal);
        } catch (RuntimeException failure) {
            LOGGER.warn("Meal document write failed mealId={}: {}", mealId, failure.getClass().getName());
            // A failed write may have reached Firestore. Verify before removing the image.
            try {
                if (store.find(uid, mealId).isPresent()) {
                    return meal;
                }
                store.deleteImage(imagePath);
            } catch (RuntimeException cleanupFailure) {
                LOGGER.warn("Meal upload cleanup failed mealId={}: {}", mealId, cleanupFailure.getClass().getName());
            }
            throw failure;
        }
        return meal;
    }

    GetMealAnalysesResponse list(String uid) {
        return new GetMealAnalysesResponse(store.list(uid));
    }

    MealAnalysisResponse get(String uid, String mealId) {
        return requireOwned(uid, mealId).response();
    }

    void delete(String uid, String mealId) {
        MealStore.OwnedMeal meal = requireOwned(uid, mealId);
        store.deleteImage(meal.imagePath());
        store.delete(mealId);
    }

    private MealStore.OwnedMeal requireOwned(String uid, String mealId) {
        return store.find(uid, mealId)
                .orElseThrow(() -> new ResourceNotFoundException("Meal analysis not found."));
    }

    private void validateLength(String value, String field, int max) {
        if (value != null && value.length() > max) {
            throw new MealRequestException(HttpStatus.BAD_REQUEST, field, "Must be at most " + max + " characters.");
        }
    }

    private byte[] readImage(MultipartFile image) {
        if (image.getSize() > MAX_IMAGE_BYTES) {
            throw imageTooLarge();
        }
        try (var input = image.getInputStream()) {
            byte[] bytes = input.readNBytes((int) MAX_IMAGE_BYTES + 1);
            if (bytes.length > MAX_IMAGE_BYTES) {
                throw imageTooLarge();
            }
            return bytes;
        } catch (IOException exception) {
            throw new MealRequestException(HttpStatus.BAD_REQUEST, "image", "Meal image could not be read.");
        }
    }

    private MealRequestException imageTooLarge() {
        return new MealRequestException(HttpStatus.PAYLOAD_TOO_LARGE, "image", "Meal image exceeds 5 MiB.");
    }

    private String detectMediaType(byte[] bytes) {
        if (hasSignature(bytes, 0, 0xFF, 0xD8, 0xFF)) {
            return "image/jpeg";
        }
        if (hasSignature(bytes, 0, 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A)) {
            return "image/png";
        }
        if (hasSignature(bytes, 0, 'R', 'I', 'F', 'F')
                && hasSignature(bytes, 8, 'W', 'E', 'B', 'P')) {
            return "image/webp";
        }
        throw new MealRequestException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "image", "Use a JPEG, PNG, or WebP image.");
    }

    private boolean hasSignature(byte[] bytes, int offset, int... signature) {
        if (bytes.length < offset + signature.length) {
            return false;
        }
        for (int i = 0; i < signature.length; i++) {
            if (Byte.toUnsignedInt(bytes[offset + i]) != signature[i]) {
                return false;
            }
        }
        return true;
    }
}
