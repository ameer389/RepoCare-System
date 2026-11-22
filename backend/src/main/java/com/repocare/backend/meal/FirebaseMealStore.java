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
import com.repocare.backend.meal.dto.MealAnalysisResponse;
import java.time.Instant;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Repository;

@Repository
@Profile("!test")
class FirebaseMealStore implements MealStore {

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
                .sorted(Comparator.comparing(MealAnalysisResponse::createdAt).reversed()
                        .thenComparing(MealAnalysisResponse::mealId))
                .toList();
    }

    @Override
    public Optional<OwnedMeal> find(String uid, String mealId) {
        if (mealId.contains("/")) {
            return Optional.empty();
        }
        DocumentSnapshot document = await(meals.document(mealId).get());
        if (!document.exists() || !uid.equals(document.getString("uid"))) {
            return Optional.empty();
        }
        return Optional.of(new OwnedMeal(toResponse(document), document.getString("imagePath")));
    }

    @Override
    public void delete(String mealId) {
        await(meals.document(mealId).delete());
    }

    @SuppressWarnings("unchecked")
    private MealAnalysisResponse toResponse(DocumentSnapshot document) {
        List<Map<String, Object>> foods = (List<Map<String, Object>>) document.get("detectedFoods");
        Long calories = document.getLong("estimatedCalories");
        return new MealAnalysisResponse(
                document.getId(),
                document.getString("mealName"),
                MealAiResult.Status.valueOf(document.getString("status")),
                foods.stream().map(food -> new MealAiResult.DetectedFood((String) food.get("name"), null)).toList(),
                calories == null ? null : Math.toIntExact(calories),
                document.getString("nutritionSummary"),
                MealAiResult.RiskLevel.UNKNOWN,
                toInstant(document.getTimestamp("createdAt")),
                toInstant(document.getTimestamp("updatedAt")));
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
