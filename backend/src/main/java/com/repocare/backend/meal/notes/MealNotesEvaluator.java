package com.repocare.backend.meal.notes;

import com.repocare.backend.ai.meal.FoodCategory;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * Pure matching of a meal's categories against {@link MealNotesTable} (shared/domain/meal-notes.md, Rules): a row
 * matches when the meal has one of its categories and one of its conditions holds for the newest value; the note
 * refers to the first condition that holds. At most one note per row, in table order.
 */
public final class MealNotesEvaluator {

    private MealNotesEvaluator() {
    }

    public static List<StoredMealNote> evaluate(Collection<FoodCategory> categories, Map<String, NewestResult> newest) {
        if (categories == null || categories.isEmpty() || newest == null || newest.isEmpty()) {
            return List.of();
        }
        List<StoredMealNote> notes = new ArrayList<>();
        for (MealNotesTable.Row row : MealNotesTable.ROWS) {
            if (row.categories().stream().noneMatch(categories::contains)) {
                continue;
            }
            for (MealNotesTable.Condition condition : row.conditions()) {
                NewestResult result = newest.get(condition.biomarker());
                if (result != null && condition.flag().equals(result.flag()) && result.reportDate() != null) {
                    notes.add(new StoredMealNote(row.key(), condition.biomarker(), condition.flag(), result.reportId(),
                            result.reportDate(), result.standardRange()));
                    break;
                }
            }
        }
        return List.copyOf(notes);
    }
}
