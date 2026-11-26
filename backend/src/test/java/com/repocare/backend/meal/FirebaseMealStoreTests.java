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
import com.repocare.backend.meal.dto.MealAnalysisResponse;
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

        assertThat(store.list("caller")).extracting(MealAnalysisResponse::mealId)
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

        List<MealAnalysisResponse> history = store.list("caller");

        assertThat(history).extracting(MealAnalysisResponse::mealId).containsExactly("no-foods", "valid");
        MealAnalysisResponse defaults = history.get(0);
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
