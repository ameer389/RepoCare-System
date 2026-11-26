package com.repocare.backend.meal.notes;

import static org.assertj.core.api.Assertions.assertThat;

import com.repocare.backend.ai.meal.FoodCategory;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** Every row of shared/domain/meal-notes.md: each category and condition matches; every other case does not. */
class MealNotesEvaluatorTests {

    private static final LocalDate DATE = LocalDate.parse("2026-06-20");

    /** Every (row, category, condition) combination of the table. */
    static Stream<Arguments> rowCases() {
        List<Arguments> cases = new ArrayList<>();
        for (MealNotesTable.Row row : MealNotesTable.ROWS) {
            for (FoodCategory category : row.categories()) {
                for (MealNotesTable.Condition condition : row.conditions()) {
                    cases.add(Arguments.of(row.key(), category, condition.biomarker(), condition.flag()));
                }
            }
        }
        return cases.stream();
    }

    @ParameterizedTest(name = "{0}: {1} + {2} {3}")
    @MethodSource("rowCases")
    void rowMatchesItsCategoryAndCondition(String key, FoodCategory category, String biomarker, String flag) {
        List<StoredMealNote> notes = MealNotesEvaluator.evaluate(List.of(category),
                Map.of(biomarker, result(biomarker, flag)));

        assertThat(notes).filteredOn(note -> note.key().equals(key)).singleElement().satisfies(note -> {
            assertThat(note.biomarker()).isEqualTo(biomarker);
            assertThat(note.flag()).isEqualTo(flag);
            assertThat(note.reportDate()).isEqualTo(DATE);
            assertThat(note.reportId()).isEqualTo("rep-1");
        });
    }

    @ParameterizedTest(name = "{0}: {1} + {2} not {3}")
    @MethodSource("rowCases")
    void rowDoesNotMatchANormalNullOrOppositeFlag(String key, FoodCategory category, String biomarker, String flag) {
        String opposite = MealNotesTable.HIGH.equals(flag) ? MealNotesTable.LOW : MealNotesTable.HIGH;
        for (String other : new String[]{"NORMAL", null, opposite}) {
            assertThat(MealNotesEvaluator.evaluate(List.of(category), Map.of(biomarker, result(biomarker, other))))
                    .extracting(StoredMealNote::key).doesNotContain(key);
        }
    }

    @ParameterizedTest(name = "{0}: other categories")
    @MethodSource("rowCases")
    void rowDoesNotMatchAnyOtherCategory(String key, FoodCategory category, String biomarker, String flag) {
        MealNotesTable.Row row = MealNotesTable.row(key).orElseThrow();
        EnumSet<FoodCategory> others = EnumSet.allOf(FoodCategory.class);
        others.removeAll(row.categories());
        assertThat(MealNotesEvaluator.evaluate(others, Map.of(biomarker, result(biomarker, flag))))
                .extracting(StoredMealNote::key).doesNotContain(key);
    }

    @Test
    void noReportResultsMeansNoNotes() {
        assertThat(MealNotesEvaluator.evaluate(EnumSet.allOf(FoodCategory.class), Map.of())).isEmpty();
        assertThat(MealNotesEvaluator.evaluate(List.of(), Map.of("HBA1C", result("HBA1C", "HIGH")))).isEmpty();
    }

    @Test
    void theFirstConditionThatHoldsIsTheOneNamedAndEachRowGivesOneNote() {
        List<StoredMealNote> notes = MealNotesEvaluator.evaluate(
                List.of(FoodCategory.SUGARY_DRINK, FoodCategory.FRIED_FOOD, FoodCategory.FAST_FOOD),
                Map.of("TRIGLYCERIDES", result("TRIGLYCERIDES", "HIGH"),
                        "GLUCOSE_FASTING", result("GLUCOSE_FASTING", "HIGH"),
                        "HDL_C", result("HDL_C", "LOW")));

        assertThat(notes).extracting(StoredMealNote::key, StoredMealNote::biomarker).containsExactly(
                org.assertj.core.groups.Tuple.tuple("SUGARY_DRINK_SUGARS", "GLUCOSE_FASTING"),
                org.assertj.core.groups.Tuple.tuple("FRIED_FAST_FOOD_FATS", "TRIGLYCERIDES"));
    }

    @Test
    void notesFollowTableOrder() {
        List<StoredMealNote> notes = MealNotesEvaluator.evaluate(
                List.of(FoodCategory.LEGUMES, FoodCategory.RED_MEAT, FoodCategory.DATES, FoodCategory.SUGARY_DRINK),
                Map.of("HBA1C", result("HBA1C", "HIGH"), "LDL_C", result("LDL_C", "HIGH"), "HGB", result("HGB", "LOW")));

        // Hemoglobin is no longer used by any row (v2), so a LOW hemoglobin gives no note.
        assertThat(notes).extracting(StoredMealNote::key).containsExactly("SUGARY_DRINK_SUGARS", "DATES_GLUCOSE",
                "VEGETABLES_LEGUMES", "MEAT_SATURATED_FAT");
    }

    @Test
    void approvedTableHasNineRowsWithUniqueKeysKindsAndKnownBiomarkers() {
        assertThat(MealNotesTable.VERSION).isEqualTo("v2");
        assertThat(MealNotesTable.ROWS).hasSize(9).allSatisfy(row -> assertThat(row.kind()).isNotNull());
        assertThat(MealNotesTable.ROWS).extracting(MealNotesTable.Row::key).doesNotHaveDuplicates();
        MealNotesTable.ROWS.forEach(row -> row.conditions().forEach(condition -> {
            assertThat(MealNotesTable.BIOMARKERS).containsKey(condition.biomarker());
            assertThat(condition.flag()).isIn(MealNotesTable.HIGH, MealNotesTable.LOW);
        }));
        assertThat(MealNotesTable.CATEGORIES).doesNotContain(FoodCategory.OTHER);
    }

    private static NewestResult result(String biomarker, String flag) {
        return new NewestResult(biomarker, flag, "rep-1", DATE, false);
    }
}
