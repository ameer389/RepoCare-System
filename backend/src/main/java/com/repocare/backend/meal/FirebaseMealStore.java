package com.repocare.backend.meal;

import com.google.api.core.ApiFuture;
import com.google.cloud.Timestamp;
import com.google.cloud.firestore.CollectionReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.storage.BlobInfo;
import com.google.cloud.storage.Bucket;
import com.google.cloud.storage.StorageException;
import com.repocare.backend.ai.meal.FoodCategory;
import com.repocare.backend.firebase.repository.FirestoreDocumentIds;
import com.repocare.backend.meal.dto.MealAnalysisStatus;
import com.repocare.backend.meal.notes.StoredMealNote;
import java.time.Instant;
import java.time.LocalDate;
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
    public void save(String uid, String imagePath, MealRecord meal) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("uid", uid);
        fields.put("mealId", meal.mealId());
        fields.put("mealName", meal.mealName());
        fields.put("imagePath", imagePath);
        fields.put("status", meal.status().name());
        fields.put("detectedFoods", meal.detectedFoods().stream().map(food -> {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("name", food.name());
            entry.put("category", food.category() == null ? null : food.category().name());
            entry.put("confidence", null);
            return entry;
        }).toList());
        fields.put("estimatedCalories", meal.estimatedCalories());
        fields.put("nutritionSummary", meal.nutritionSummary());
        fields.put("mealNotes", meal.notes().stream().map(note -> {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("key", note.key());
            entry.put("biomarker", note.biomarker());
            entry.put("flag", note.flag());
            entry.put("reportId", note.reportId());
            entry.put("reportDate", note.reportDate().toString());
            entry.put("standardRange", note.standardRange());
            return entry;
        }).toList());
        fields.put("mealNotesVersion", meal.notesVersion());
        fields.put("mealNotesStatus", meal.notesStatus().name());
        // For readers of the raw document only; the API derives riskLevel from the status and the rendered notes.
        fields.put("riskLevel", MealResponses.storedRiskLevel(meal).name());
        fields.put("createdAt", toTimestamp(meal.createdAt()));
        fields.put("updatedAt", toTimestamp(meal.updatedAt()));
        await(meals.document(meal.mealId()).create(fields));
    }

    @Override
    public List<MealRecord> list(String uid) {
        return await(meals.whereEqualTo("uid", uid).get()).getDocuments().stream()
                .map(this::toRecord)
                .flatMap(Optional::stream)
                .sorted(Comparator.comparing(MealRecord::createdAt).reversed()
                        .thenComparing(MealRecord::mealId))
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
        return toRecord(document).map(meal -> new OwnedMeal(meal, document.getString("imagePath")));
    }

    @Override
    public void delete(String mealId) {
        await(meals.document(mealId).delete());
    }

    /**
     * Empty, with a WARN carrying only the meal id, when a stored document lacks a required field or has an unknown
     * value, so one bad document never fails the whole history (MA-7). Missing {@code updatedAt} falls back to
     * {@code createdAt}; a missing {@code detectedFoods} list or calorie value is treated as none. The fields added with
     * meal notes are optional: a food without {@code category} has a null category, and a meal without
     * {@code mealNotesStatus} (stored before meal notes) has no notes. A malformed note entry is left out on its own.
     */
    private Optional<MealRecord> toRecord(DocumentSnapshot document) {
        try {
            Timestamp createdAt = document.getTimestamp("createdAt");
            Timestamp updatedAt = document.getTimestamp("updatedAt");
            Long calories = document.getLong("estimatedCalories");
            String status = document.getString("status");
            if (createdAt == null || status == null) {
                return skipped(document);
            }
            List<MealRecord.StoredFood> foods = new ArrayList<>();
            Object storedFoods = document.get("detectedFoods");
            if (storedFoods instanceof List<?> entries) {
                for (Object entry : entries) {
                    if (!(entry instanceof Map<?, ?> food) || !(food.get("name") instanceof String name)) {
                        return skipped(document);
                    }
                    foods.add(new MealRecord.StoredFood(name, FoodCategory.fromStored(food.get("category"))));
                }
            } else if (storedFoods != null) {
                return skipped(document);
            }
            MealRecord.NotesStatus notesStatus = notesStatus(document.get("mealNotesStatus"));
            List<StoredMealNote> notes = notesStatus == MealRecord.NotesStatus.EVALUATED
                    ? storedNotes(document) : List.of();
            return Optional.of(new MealRecord(
                    document.getId(),
                    document.getString("mealName"),
                    MealAnalysisStatus.valueOf(status),
                    foods,
                    calories == null ? null : Math.toIntExact(calories),
                    document.getString("nutritionSummary"),
                    notes,
                    document.get("mealNotesVersion") instanceof String version ? version : null,
                    notesStatus,
                    toInstant(createdAt),
                    toInstant(updatedAt == null ? createdAt : updatedAt)));
        } catch (RuntimeException invalidField) {
            // Wrong field types (getTimestamp/getLong/getString throw) or an unknown status name.
            return skipped(document);
        }
    }

    private static MealRecord.NotesStatus notesStatus(Object stored) {
        if (stored instanceof String name) {
            try {
                return MealRecord.NotesStatus.valueOf(name);
            } catch (IllegalArgumentException unknown) {
                return MealRecord.NotesStatus.NOT_EVALUATED;
            }
        }
        return MealRecord.NotesStatus.NOT_EVALUATED;
    }

    private List<StoredMealNote> storedNotes(DocumentSnapshot document) {
        if (!(document.get("mealNotes") instanceof List<?> entries)) {
            return List.of();
        }
        List<StoredMealNote> notes = new ArrayList<>();
        boolean malformed = false;
        for (Object entry : entries) {
            try {
                if (entry instanceof Map<?, ?> note
                        && note.get("key") instanceof String key
                        && note.get("biomarker") instanceof String biomarker
                        && note.get("flag") instanceof String flag
                        && note.get("reportDate") instanceof String reportDate) {
                    notes.add(new StoredMealNote(key, biomarker, flag,
                            note.get("reportId") instanceof String reportId ? reportId : null,
                            LocalDate.parse(reportDate), Boolean.TRUE.equals(note.get("standardRange"))));
                    continue;
                }
            } catch (RuntimeException invalidDate) {
                // An unparseable reportDate: treated as malformed below.
            }
            malformed = true;
        }
        if (malformed) {
            LOGGER.warn("Skipped unreadable meal note entry mealId={}", document.getId());
        }
        return notes;
    }

    private Optional<MealRecord> skipped(DocumentSnapshot document) {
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
