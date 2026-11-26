package com.repocare.backend.meal;

import com.google.api.core.ApiFuture;
import com.google.cloud.Timestamp;
import com.google.cloud.firestore.CollectionReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.storage.BlobInfo;
import com.google.cloud.storage.Bucket;
import com.google.cloud.storage.StorageException;
import com.repocare.backend.ai.meal.MealAiResult;
import com.repocare.backend.firebase.repository.FirestoreDocumentIds;
import com.repocare.backend.meal.dto.MealAnalysisResponse;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Repository;

@Repository
@Profile("!test")
class FirebaseMealStore implements MealStore {

    private static final Logger LOGGER = LoggerFactory.getLogger(FirebaseMealStore.class);

    private final CollectionReference meals;
    private final Bucket bucket;

    FirebaseMealStore(Firestore firestore, Bucket bucket) {
        this.meals = firestore.collection("mealAnalyses");
        this.bucket = bucket;
    }

    @Override
    public void storeImage(String path, byte[] image, String mediaType) {
        try {
            BlobInfo blob = BlobInfo.newBuilder(bucket.getName(), path).setContentType(mediaType).build();
            bucket.getStorage().create(blob, image);
        } catch (StorageException exception) {
            throw new MealStorageException(exception);
        }
    }

    @Override
    public void deleteImage(String path) {
        try {
            bucket.getStorage().delete(bucket.getName(), path);
        } catch (StorageException exception) {
            throw new MealStorageException(exception);
        }
    }

    @Override
    public void save(String uid, String imagePath, MealAnalysisResponse meal) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("uid", uid);
        fields.put("mealId", meal.mealId());
        fields.put("mealName", meal.mealName());
        fields.put("imagePath", imagePath);
        fields.put("status", meal.status().name());
        fields.put("detectedFoods", meal.detectedFoods().stream().map(food -> {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("name", food.name());
            entry.put("confidence", null);
            return entry;
        }).toList());
        fields.put("estimatedCalories", meal.estimatedCalories());
        fields.put("nutritionSummary", meal.nutritionSummary());
        fields.put("riskLevel", meal.riskLevel().name());
        fields.put("createdAt", toTimestamp(meal.createdAt()));
        fields.put("updatedAt", toTimestamp(meal.updatedAt()));
        await(meals.document(meal.mealId()).create(fields));
    }

    @Override
    public List<MealAnalysisResponse> list(String uid) {
        return await(meals.whereEqualTo("uid", uid).get()).getDocuments().stream()
                .map(this::toResponse)
                .flatMap(Optional::stream)
                .sorted(Comparator.comparing(MealAnalysisResponse::createdAt).reversed()
                        .thenComparing(MealAnalysisResponse::mealId))
                .toList();
    }

    @Override
    public Optional<OwnedMeal> find(String uid, String mealId) {
        // Reserved (__x__), dotted or overlong ids would make Firestore fail with 500; they cannot name a meal (MA-6).
        if (!FirestoreDocumentIds.isDirectDocumentId(mealId)) {
            return Optional.empty();
        }
        DocumentSnapshot document = await(meals.document(mealId).get());
        if (!document.exists() || !uid.equals(document.getString("uid"))) {
            return Optional.empty();
        }
        return toResponse(document).map(response -> new OwnedMeal(response, document.getString("imagePath")));
    }

    @Override
    public void delete(String mealId) {
        await(meals.document(mealId).delete());
    }

    /**
     * Empty, with a WARN carrying only the meal id, when a stored document lacks a required field or has an unknown
     * value, so one bad document never fails the whole history (MA-7). Missing {@code updatedAt} falls back to
     * {@code createdAt}; a missing {@code detectedFoods} list or calorie value is treated as none.
     */
    private Optional<MealAnalysisResponse> toResponse(DocumentSnapshot document) {
        try {
            Timestamp createdAt = document.getTimestamp("createdAt");
            Timestamp updatedAt = document.getTimestamp("updatedAt");
            Long calories = document.getLong("estimatedCalories");
            String status = document.getString("status");
            if (createdAt == null || status == null) {
                return skipped(document);
            }
            List<MealAiResult.DetectedFood> foods = new ArrayList<>();
            Object storedFoods = document.get("detectedFoods");
            if (storedFoods instanceof List<?> entries) {
                for (Object entry : entries) {
                    if (!(entry instanceof Map<?, ?> food) || !(food.get("name") instanceof String name)) {
                        return skipped(document);
                    }
                    foods.add(new MealAiResult.DetectedFood(name, null));
                }
            } else if (storedFoods != null) {
                return skipped(document);
            }
            return Optional.of(new MealAnalysisResponse(
                    document.getId(),
                    document.getString("mealName"),
                    MealAiResult.Status.valueOf(status),
                    List.copyOf(foods),
                    calories == null ? null : Math.toIntExact(calories),
                    document.getString("nutritionSummary"),
                    MealAiResult.RiskLevel.UNKNOWN,
                    toInstant(createdAt),
                    toInstant(updatedAt == null ? createdAt : updatedAt)));
        } catch (RuntimeException invalidField) {
            // Wrong field types (getTimestamp/getLong/getString throw) or an unknown status name.
            return skipped(document);
        }
    }

    private Optional<MealAnalysisResponse> skipped(DocumentSnapshot document) {
        LOGGER.warn("Skipped unreadable meal document mealId={}", document.getId());
        return Optional.empty();
    }

    private Timestamp toTimestamp(Instant value) {
        return Timestamp.ofTimeSecondsAndNanos(value.getEpochSecond(), value.getNano());
    }

    private Instant toInstant(Timestamp value) {
        return Instant.ofEpochSecond(value.getSeconds(), value.getNanos());
    }

    private <T> T await(ApiFuture<T> future) {
        try {
            return future.get();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new MealStorageException(exception);
        } catch (ExecutionException exception) {
            throw new MealStorageException(exception);
        }
    }
}
