package com.repocare.backend.meal.notes;

import static org.assertj.core.api.Assertions.assertThat;

import com.repocare.backend.ai.chat.AiChatSafetyPolicy;
import com.repocare.backend.ai.chat.PersonalClaimSafetyPolicy;
import com.repocare.backend.ai.response.SourceProjection;
import com.repocare.backend.insight.InsightLanguage;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** The approved wording in English and Arabic, and the wording limits on every possible note text. */
class MealNoteRendererTests {

    private static final LocalDate DATE = LocalDate.parse("2026-06-20");

    @Test
    void englishNoteIsFindingRowTextAndClosing() {
        var note = MealNoteRenderer.render(new StoredMealNote("SUGARY_DRINK_SUGARS", "HBA1C", "HIGH", "rep-1", DATE,
                false), InsightLanguage.ENGLISH).orElseThrow();

        assertThat(note.text()).isEqualTo("Your report from 2026-06-20 shows HbA1c above the reference range. WHO "
                + "advises limiting free sugars to less than 10% of daily energy; sugary drinks are a main source. You "
                + "may want to discuss your diet with your doctor.");
        assertThat(note.source()).isEqualTo("WHO Healthy diet fact sheet");
        assertThat(note.biomarker()).isEqualTo("HBA1C");
        assertThat(note.reportDate()).isEqualTo(DATE);
    }

    @Test
    void arabicNoteUsesTheArabicTableTextAndIsolatesTheDate() {
        var note = MealNoteRenderer.render(new StoredMealNote("IRON_FOODS_HEMOGLOBIN", "HGB", "LOW", "rep-1", DATE,
                false), InsightLanguage.ARABIC).orElseThrow();

        assertThat(note.text()).isEqualTo("يُظهر تقريرك بتاريخ ⁦2026-06-20⁩ أن الهيموغلوبين أقل من النطاق "
                + "المرجعي. تحتوي هذه الوجبة على أطعمة تذكرها النخلة الغذائية الصحية مصادرَ للحديد، مثل اللحوم والدواجن "
                + "والأسماك والبقوليات. قد ترغب في مناقشة نظامك الغذائي مع طبيبك.");
        assertThat(note.source()).isEqualTo("النخلة الغذائية الصحية، وزارة الصحة السعودية");
    }

    @Test
    void standardRangeFlagsUseTheStandardRangeWording() {
        var high = MealNoteRenderer.render(new StoredMealNote("MEAT_SATURATED_FAT", "LDL_C", "HIGH", null, DATE, true),
                InsightLanguage.ENGLISH).orElseThrow();
        var low = MealNoteRenderer.render(new StoredMealNote("FRIED_FAST_FOOD_FATS", "HDL_C", "LOW", null, DATE, true),
                InsightLanguage.ARABIC).orElseThrow();

        assertThat(high.text()).startsWith("Your report from 2026-06-20 shows LDL cholesterol above the standard "
                + "reference range. ");
        assertThat(low.text()).startsWith("يُظهر تقريرك بتاريخ ⁦2026-06-20⁩ أن الكوليسترول HDL أقل من "
                + "النطاق المرجعي القياسي. ");
    }

    @Test
    void outdatedStoredNotesAreNotRendered() {
        assertThat(MealNoteRenderer.render(new StoredMealNote("RETIRED", "HBA1C", "HIGH", null, DATE, false),
                InsightLanguage.ENGLISH)).isEmpty();
        // A condition the row does not have (HGB HIGH) and a biomarker the table does not name.
        assertThat(MealNoteRenderer.render(new StoredMealNote("IRON_FOODS_HEMOGLOBIN", "HGB", "HIGH", null, DATE, false),
                InsightLanguage.ENGLISH)).isEmpty();
        assertThat(MealNoteRenderer.render(new StoredMealNote("SWEETS_SUGARS", "ALT", "HIGH", null, DATE, false),
                InsightLanguage.ENGLISH)).isEmpty();
    }

    static Stream<Arguments> everyNote() {
        List<Arguments> cases = new ArrayList<>();
        for (MealNotesTable.Row row : MealNotesTable.ROWS) {
            for (MealNotesTable.Condition condition : row.conditions()) {
                for (boolean standard : new boolean[]{false, true}) {
                    for (InsightLanguage language : InsightLanguage.values()) {
                        cases.add(Arguments.of(new StoredMealNote(row.key(), condition.biomarker(), condition.flag(),
                                "rep-1", DATE, standard), language));
                    }
                }
            }
        }
        return cases.stream();
    }

    @ParameterizedTest
    @MethodSource("everyNote")
    void everyNoteFollowsTheWordingRules(StoredMealNote stored, InsightLanguage language) {
        String text = MealNoteRenderer.render(stored, language).orElseThrow().text();
        String lower = text.toLowerCase(Locale.ROOT);

        // Informational only: no risk/danger words, no causation, no diagnosis or treatment.
        assertThat(lower).doesNotContain("risk", "danger", "caused", "raised your", "lowered your", "diagnos", "treat",
                "dose", "insulin", "medication", "خطر", "سبب", "رفع", "تشخيص", "علاج", "دواء", "جرعة");
        assertThat(text).contains(language == InsightLanguage.ARABIC ? "⁦2026-06-20⁩" : "2026-06-20");
        assertThat(text).endsWith(MealNoteRenderer.closing(language));
        if (language == InsightLanguage.ARABIC) {
            assertThat(text).doesNotContainPattern("[A-Za-z]{4,}(?<!HbA1c)");
        }
        // The chat safety checks (personal claims, with and without marker names; the final response check) accept
        // the approved wording as it stands, so chat can show it unchanged.
        assertThat(PersonalClaimSafetyPolicy.forSource(SourceProjection.Kind.HEALTH_SUMMARY)
                .find(text, PersonalClaimSafetyPolicy.AnswerKind.PERSONAL)).isEmpty();
        assertThat(PersonalClaimSafetyPolicy.withoutUserData()
                .find(text, PersonalClaimSafetyPolicy.AnswerKind.PERSONAL)).isEmpty();
        assertThat(new AiChatSafetyPolicy().validateGeneratedResponse(text).medicalFallback()).isFalse();
    }
}
