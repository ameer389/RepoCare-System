package com.repocare.backend.meal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.google.api.core.ApiFutures;
import com.google.cloud.Timestamp;
import com.google.cloud.firestore.CollectionReference;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.Query;
import com.google.cloud.firestore.QueryDocumentSnapshot;
import com.google.cloud.firestore.QuerySnapshot;
import com.google.cloud.storage.Bucket;
import com.repocare.backend.ai.meal.FoodCategory;
import com.repocare.backend.insight.InsightLanguage;
import com.repocare.backend.meal.dto.MealAnalysisStatus;
import com.repocare.backend.meal.dto.MealRiskLevel;
import com.repocare.backend.meal.notes.MealNotesTable;
import com.repocare.backend.meal.notes.StoredMealNote;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

@org.junit.jupiter.api.extension.ExtendWith(org.springframework.boot.test.system.OutputCaptureExtension.class)
class FirebaseMealStoreTests {

    private final Firestore firestore = mock(Firestore.class);
    private final CollectionReference meals = mock(CollectionReference.class);
    private FirebaseMealStore store;

    @BeforeEach
    void setUp() {
        when(firestore.collection("mealAnalyses")).thenReturn(meals);
        store = new FirebaseMealStore(firestore, mock(Bucket.class));
    }

    @Test
    void findChecksOwnershipBeforeReadingAnalysis() {
        DocumentReference ref = mock(DocumentReference.class);
        DocumentSnapshot document = mock(DocumentSnapshot.class);
        when(meals.document("meal-1")).thenReturn(ref);
        when(ref.get()).thenReturn(ApiFutures.immediateFuture(document));
        when(document.exists()).thenReturn(true);
        when(document.getString("uid")).thenReturn("other-user");

        assertThat(store.find("caller", "meal-1")).isEmpty();
    }

    @Test
    void historyQueriesOnlyTheCallerAndSortsNewestFirst() {
        Query query = mock(Query.class);
        QuerySnapshot results = mock(QuerySnapshot.class);
        when(meals.whereEqualTo("uid", "caller")).thenReturn(query);
        when(query.get()).thenReturn(ApiFutures.immediateFuture(results));
        List<QueryDocumentSnapshot> documents = List.of(result("older", 1), result("newer", 2));
        when(results.getDocuments()).thenReturn(documents);

        assertThat(store.list("caller")).extracting(MealRecord::mealId)
                .containsExactly("newer", "older");
        verify(meals).whereEqualTo("uid", "caller");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"__reserved__", ".", "..", "a/b", " "})
    void idsThatCannotNameADocumentAreNotFoundWithoutReadingFirestore(String mealId) {
        assertThat(store.find("caller", mealId)).isEmpty();
        assertThat(store.find("caller", "x".repeat(1501))).isEmpty();
        org.mockito.Mockito.verify(meals, org.mockito.Mockito.never()).document(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void partialDocumentsAreSkippedInHistoryInsteadOfFailingIt(
            org.springframework.boot.test.system.CapturedOutput output) {
        Query query = mock(Query.class);
        QuerySnapshot results = mock(QuerySnapshot.class);
        when(meals.whereEqualTo("uid", "caller")).thenReturn(query);
        when(query.get()).thenReturn(ApiFutures.immediateFuture(results));
        QueryDocumentSnapshot noStatus = result("no-status", 3);
        when(noStatus.getString("status")).thenReturn(null);
        QueryDocumentSnapshot unknownStatus = result("unknown-status", 4);
        when(unknownStatus.getString("status")).thenReturn("PROCESSING");
        QueryDocumentSnapshot noCreatedAt = result("no-created-at", 5);
        when(noCreatedAt.getTimestamp("createdAt")).thenReturn(null);
        QueryDocumentSnapshot badFood = result("bad-food", 6);
        when(badFood.get("detectedFoods")).thenReturn(List.of("SENTINEL-FOOD"));
        QueryDocumentSnapshot noFoodsNoUpdatedAt = result("no-foods", 7);
        when(noFoodsNoUpdatedAt.get("detectedFoods")).thenReturn(null);
        when(noFoodsNoUpdatedAt.getTimestamp("updatedAt")).thenReturn(null);
        QueryDocumentSnapshot valid = result("valid", 1);
        when(results.getDocuments()).thenReturn(List.of(
                valid, noStatus, unknownStatus, noCreatedAt, badFood, noFoodsNoUpdatedAt));

        List<MealRecord> history = store.list("caller");

        assertThat(history).extracting(MealRecord::mealId).containsExactly("no-foods", "valid");
        MealRecord defaults = history.get(0);
        assertThat(defaults.detectedFoods()).isEmpty();
        assertThat(defaults.updatedAt()).isEqualTo(defaults.createdAt());
        assertThat(output.getOut()).contains("Skipped unreadable meal document mealId=no-status",
                "mealId=unknown-status", "mealId=no-created-at", "mealId=bad-food");
        assertThat(output.getAll()).doesNotContain("SENTINEL-FOOD");
    }

    @Test
    void partialDocumentByIdIsNotFound() {
        DocumentReference ref = mock(DocumentReference.class);
        DocumentSnapshot document = mock(DocumentSnapshot.class);
        when(meals.document("meal-1")).thenReturn(ref);
        when(ref.get()).thenReturn(ApiFutures.immediateFuture(document));
        when(document.exists()).thenReturn(true);
        when(document.getId()).thenReturn("meal-1");
        when(document.getString("uid")).thenReturn("caller");

        assertThat(store.find("caller", "meal-1")).isEmpty();
    }

    @Test
    void oldDocumentsWithoutCategoriesOrNotesHaveNullCategoriesAndNoNotes() {
        Query query = mock(Query.class);
        QuerySnapshot results = mock(QuerySnapshot.class);
        when(meals.whereEqualTo("uid", "caller")).thenReturn(query);
        when(query.get()).thenReturn(ApiFutures.immediateFuture(results));
        QueryDocumentSnapshot completed = result("old-completed", 2);
        QueryDocumentSnapshot failed = result("old-failed", 1);
        when(failed.getString("status")).thenReturn("FAILED");
        when(failed.get("detectedFoods")).thenReturn(List.of());
        when(results.getDocuments()).thenReturn(List.of(completed, failed));

        List<MealRecord> history = store.list("caller");

        assertThat(history).extracting(MealRecord::mealId).containsExactly("old-completed", "old-failed");
        MealRecord old = history.get(0);
        assertThat(old.detectedFoods()).singleElement().satisfies(food -> assertThat(food.category()).isNull());
        assertThat(old.notes()).isEmpty();
        assertThat(old.notesStatus()).isEqualTo(MealRecord.NotesStatus.NOT_EVALUATED);
        var response = MealResponses.toResponse(old, InsightLanguage.ENGLISH);
        assertThat(response.mealNotes()).isEmpty();
        assertThat(response.riskLevel()).isEqualTo(MealRiskLevel.NO_ATTENTION);
        assertThat(response.detectedFoods().get(0).category()).isNull();
        assertThat(MealResponses.toResponse(history.get(1), InsightLanguage.ENGLISH).riskLevel())
                .isEqualTo(MealRiskLevel.UNKNOWN);
    }

    @Test
    void savedFieldsReadBackAsTheSameMeal() {
        DocumentReference ref = mock(DocumentReference.class);
        when(meals.document("meal-1")).thenReturn(ref);
        org.mockito.ArgumentCaptor<Map<String, Object>> written = org.mockito.ArgumentCaptor.captor();
        when(ref.create(written.capture())).thenReturn(ApiFutures.immediateFuture(null));
        Instant created = Instant.parse("2026-11-26T08:00:00Z");
        MealRecord meal = new MealRecord("meal-1", "Lunch", MealAnalysisStatus.COMPLETED,
                List.of(new MealRecord.StoredFood("Soft drink", FoodCategory.SUGARY_DRINK),
                        new MealRecord.StoredFood("Rice", FoodCategory.WHITE_RICE_REFINED_GRAINS)),
                700, "Summary.",
                List.of(new StoredMealNote("SUGARY_DRINK_SUGARS", "HBA1C", "HIGH", "rep-1",
                        LocalDate.parse("2026-06-20"), true)),
                MealNotesTable.VERSION, MealRecord.NotesStatus.EVALUATED, created, created);

        store.save("caller", "users/caller/meal-images/meal-1/original", meal);

        Map<String, Object> fields = written.getValue();
        assertThat(fields).containsEntry("mealNotesVersion", "v2").containsEntry("mealNotesStatus", "EVALUATED")
                .containsEntry("riskLevel", "ATTENTION").doesNotContainKey("notes");
        assertThat(fields.get("detectedFoods").toString()).contains("category=SUGARY_DRINK");
        DocumentSnapshot document = snapshotOf("meal-1", fields);
        when(ref.get()).thenReturn(ApiFutures.immediateFuture(document));

        assertThat(store.find("caller", "meal-1")).hasValueSatisfying(owned -> {
            assertThat(owned.meal()).isEqualTo(meal);
            assertThat(owned.imagePath()).isEqualTo("users/caller/meal-images/meal-1/original");
        });
    }

    @Test
    void malformedNoteEntryIsLeftOutAlone(org.springframework.boot.test.system.CapturedOutput output) {
        DocumentReference ref = mock(DocumentReference.class);
        when(meals.document("meal-1")).thenReturn(ref);
        QueryDocumentSnapshot document = result("meal-1", 5);
        when(document.exists()).thenReturn(true);
        when(document.getString("uid")).thenReturn("caller");
        when(document.get("mealNotesStatus")).thenReturn("EVALUATED");
        when(document.get("mealNotes")).thenReturn(List.of(
                Map.of("key", "SWEETS_SUGARS", "biomarker", "HBA1C", "flag", "HIGH", "reportDate", "not-a-date"),
                "SENTINEL-NOTE",
                Map.of("key", "SUGARY_DRINK_SUGARS", "biomarker", "HBA1C", "flag", "HIGH", "reportDate", "2026-06-20")));
        when(ref.get()).thenReturn(ApiFutures.immediateFuture(document));

        assertThat(store.find("caller", "meal-1")).hasValueSatisfying(owned ->
                assertThat(owned.meal().notes()).extracting(StoredMealNote::key).containsExactly("SUGARY_DRINK_SUGARS"));
        assertThat(output.getOut()).contains("Skipped unreadable meal note entry mealId=meal-1");
        assertThat(output.getAll()).doesNotContain("SENTINEL");
    }

    private DocumentSnapshot snapshotOf(String id, Map<String, Object> fields) {
        DocumentSnapshot document = mock(DocumentSnapshot.class);
        when(document.exists()).thenReturn(true);
        when(document.getId()).thenReturn(id);
        when(document.get(org.mockito.ArgumentMatchers.anyString()))
                .thenAnswer(call -> fields.get(call.<String>getArgument(0)));
        when(document.getString(org.mockito.ArgumentMatchers.anyString()))
                .thenAnswer(call -> (String) fields.get(call.<String>getArgument(0)));
        when(document.getTimestamp(org.mockito.ArgumentMatchers.anyString()))
                .thenAnswer(call -> (Timestamp) fields.get(call.<String>getArgument(0)));
        when(document.getLong(org.mockito.ArgumentMatchers.anyString())).thenAnswer(call -> {
            Object value = fields.get(call.<String>getArgument(0));
            return value == null ? null : ((Number) value).longValue();
        });
        return document;
    }

    private QueryDocumentSnapshot result(String id, long seconds) {
        var document = mock(QueryDocumentSnapshot.class);
        when(document.getId()).thenReturn(id);
        when(document.get("detectedFoods")).thenReturn(List.of(Map.of("name", "Rice")));
        when(document.getString("status")).thenReturn("COMPLETED");
        when(document.getTimestamp("createdAt")).thenReturn(Timestamp.ofTimeSecondsAndNanos(seconds, 0));
        when(document.getTimestamp("updatedAt")).thenReturn(Timestamp.ofTimeSecondsAndNanos(seconds, 0));
        return document;
    }
}
