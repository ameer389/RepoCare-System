package com.repocare.backend.meal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.repocare.backend.ai.context.MealContext;
import com.repocare.backend.ai.context.MealNoteContext;
import com.repocare.backend.ai.meal.FoodCategory;
import com.repocare.backend.meal.dto.MealAnalysisStatus;
import com.repocare.backend.meal.notes.StoredMealNote;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Chat's meal history: the existing list query, then last 7 days, COMPLETED only, at most 10, minimized fields. */
class MealChatReaderTests {

    private static final Instant NOW = Instant.parse("2026-11-26T08:00:00Z");
    private final MealStore store = mock(MealStore.class);
    private final MealChatReader reader = new MealChatReader(store, Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void recentMealsAreTheCompletedOnesOfTheLastSevenDaysAtMostTen() {
        List<MealRecord> newestFirst = new ArrayList<>();
        for (int hour = 1; hour <= 12; hour++) {
            newestFirst.add(meal("meal-" + hour, NOW.minus(Duration.ofHours(hour)), MealAnalysisStatus.COMPLETED));
        }
        newestFirst.add(1, meal("failed", NOW.minus(Duration.ofMinutes(90)), MealAnalysisStatus.FAILED));
        newestFirst.add(meal("eight-days", NOW.minus(Duration.ofDays(8)), MealAnalysisStatus.COMPLETED));
        when(store.list("uid")).thenReturn(newestFirst);

        List<MealContext> meals = reader.recentMeals("uid");

        assertThat(meals).hasSize(10).extracting(MealContext::mealId).doesNotContain("failed", "eight-days")
                .startsWith("meal-1", "meal-2");
    }

    @Test
    void contextCarriesDateNameCategoriesAndNoteKeysOnly() {
        MealRecord meal = new MealRecord("meal-1", "Lunch", MealAnalysisStatus.COMPLETED,
                List.of(new MealRecord.StoredFood("FOOD-NAME-SENTINEL", FoodCategory.SUGARY_DRINK),
                        new MealRecord.StoredFood("Second soda", FoodCategory.SUGARY_DRINK),
                        new MealRecord.StoredFood("Old food", null)),
                700, "SUMMARY-SENTINEL", List.of(new StoredMealNote("SUGARY_DRINK_SUGARS", "HBA1C", "HIGH", "rep-1",
                        LocalDate.parse("2026-06-20"), false)), "v1", MealRecord.NotesStatus.EVALUATED,
                Instant.parse("2026-11-25T22:30:00Z"), Instant.parse("2026-11-25T22:30:00Z"));
        when(store.find("uid", "meal-1")).thenReturn(Optional.of(new MealStore.OwnedMeal(meal, "path")));

        MealContext context = reader.meal("uid", "meal-1").orElseThrow();

        // 22:30 UTC is already the next day in Asia/Riyadh.
        assertThat(context).isEqualTo(new MealContext("meal-1", LocalDate.parse("2026-11-26"), "Lunch",
                List.of("SUGARY_DRINK"), List.of(new MealNoteContext("SUGARY_DRINK_SUGARS", "HBA1C", "HIGH",
                        LocalDate.parse("2026-06-20"), false))));
        assertThat(context.toString()).doesNotContain("SENTINEL", "rep-1", "path");
    }

    @Test
    void failedMissingOrUnevaluatedMealsHaveNoNotes() {
        when(store.find("uid", "failed")).thenReturn(Optional.of(new MealStore.OwnedMeal(
                meal("failed", NOW, MealAnalysisStatus.FAILED), "path")));
        when(store.find("uid", "missing")).thenReturn(Optional.empty());
        MealRecord unavailable = new MealRecord("unavailable", null, MealAnalysisStatus.COMPLETED, List.of(), null,
                "Summary", List.of(new StoredMealNote("SWEETS_SUGARS", "HBA1C", "HIGH", null, LocalDate.EPOCH, false)),
                "v1", MealRecord.NotesStatus.UNAVAILABLE, NOW, NOW);
        when(store.find("uid", "unavailable")).thenReturn(Optional.of(new MealStore.OwnedMeal(unavailable, "path")));

        assertThat(reader.meal("uid", "failed")).isEmpty();
        assertThat(reader.meal("uid", "missing")).isEmpty();
        assertThat(reader.meal("uid", "unavailable")).hasValueSatisfying(meal -> assertThat(meal.notes()).isEmpty());
    }

    private static MealRecord meal(String id, Instant created, MealAnalysisStatus status) {
        return new MealRecord(id, null, status, List.of(), null, "Summary", List.of(), null,
                MealRecord.NotesStatus.NOT_EVALUATED, created, created);
    }
}
