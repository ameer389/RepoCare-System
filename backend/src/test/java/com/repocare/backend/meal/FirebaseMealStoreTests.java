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
