package com.repocare.backend.meal.notes;

import com.repocare.backend.insight.InsightLanguage;
import java.time.LocalDate;
import java.util.Optional;

/**
 * Renders a stored note with the approved wording: finding sentence + row text (+ closing sentence). The result value
 * itself is never part of the text. Empty when the key, biomarker or condition is no longer in the current table, so
 * an outdated stored note is left out rather than shown with wrong wording.
 */
public final class MealNoteRenderer {

    /** Left-to-right isolate around the date inside Arabic text (U+2066 … U+2069). */
    static final String LRI = "\u2066";
    static final String PDI = "\u2069";

    private MealNoteRenderer() {
    }

    /** Full note text, as returned by the Meal Analysis API. */
    public static Optional<RenderedMealNote> render(StoredMealNote note, InsightLanguage language) {
        return render(note, language, true);
    }

    /** withClosing false: the chat answer adds the closing sentence once after all notes. */
    public static Optional<RenderedMealNote> render(StoredMealNote note, InsightLanguage language, boolean withClosing) {
        if (note == null) {
            return Optional.empty();
        }
        var row = MealNotesTable.row(note.key());
        var name = MealNotesTable.BIOMARKERS.get(note.biomarker());
        if (row.isEmpty() || name == null || note.reportDate() == null || !row.get().conditions()
                .contains(new MealNotesTable.Condition(note.biomarker(), note.flag()))) {
            return Optional.empty();
        }
        boolean arabic = language == InsightLanguage.ARABIC;
        MealNotesTable.Sentence finding = finding(note.flag(), note.standardRange());
        String text = (arabic ? finding.ar() : finding.en())
                .replace("{date}", date(note.reportDate(), arabic))
                .replace("{biomarker}", arabic ? name.ar() : name.en())
                + " " + (arabic ? row.get().ar() : row.get().en());
        if (withClosing) {
            text += " " + closing(language);
        }
        var source = row.get().source();
        return Optional.of(new RenderedMealNote(note.key(), row.get().kind(), text, note.biomarker(), note.reportDate(),
                arabic ? source.ar() : source.en()));
    }

    public static String closing(InsightLanguage language) {
        return language == InsightLanguage.ARABIC ? MealNotesTable.CLOSING.ar() : MealNotesTable.CLOSING.en();
    }

    /** yyyy-MM-dd; inside Arabic text wrapped in a left-to-right isolate. */
    public static String date(LocalDate date, boolean arabic) {
        return arabic ? LRI + date + PDI : date.toString();
    }

    private static MealNotesTable.Sentence finding(String flag, boolean standardRange) {
        boolean low = MealNotesTable.LOW.equals(flag);
        if (standardRange) {
            return low ? MealNotesTable.FINDING_LOW_STANDARD : MealNotesTable.FINDING_HIGH_STANDARD;
        }
        return low ? MealNotesTable.FINDING_LOW : MealNotesTable.FINDING_HIGH;
    }
}
