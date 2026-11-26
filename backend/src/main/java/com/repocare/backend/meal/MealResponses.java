package com.repocare.backend.meal;

import com.repocare.backend.insight.InsightLanguage;
import com.repocare.backend.meal.dto.DetectedFoodResponse;
import com.repocare.backend.meal.dto.MealAnalysisResponse;
import com.repocare.backend.meal.dto.MealAnalysisStatus;
import com.repocare.backend.meal.dto.MealNoteResponse;
import com.repocare.backend.meal.dto.MealRiskLevel;
import com.repocare.backend.meal.notes.MealNoteRenderer;
import com.repocare.backend.meal.notes.MealNotesTable;
import java.util.List;
import java.util.Optional;

/** Maps a stored meal to the API response, rendering the stored note keys in the request language. */
final class MealResponses {

    private MealResponses() {
    }

    static MealAnalysisResponse toResponse(MealRecord meal, InsightLanguage language) {
        List<MealNoteResponse> notes = notes(meal, language);
        return new MealAnalysisResponse(
                meal.mealId(),
                meal.mealName(),
                meal.status(),
                meal.detectedFoods().stream()
                        .map(food -> new DetectedFoodResponse(food.name(),
                                food.category() == null ? null : food.category().name(), null))
                        .toList(),
                meal.estimatedCalories(),
                meal.nutritionSummary(),
                notes,
                riskLevel(meal, notes),
                meal.createdAt(),
                meal.updatedAt());
    }

    /** The language-independent level written to the document at analysis time. */
    static MealRiskLevel storedRiskLevel(MealRecord meal) {
        return riskLevel(meal, notes(meal, InsightLanguage.ENGLISH));
    }

    /** Only notes still in the current table are shown; an outdated stored key is left out. */
    private static List<MealNoteResponse> notes(MealRecord meal, InsightLanguage language) {
        if (meal.status() != MealAnalysisStatus.COMPLETED || meal.notesStatus() != MealRecord.NotesStatus.EVALUATED) {
            return List.of();
        }
        return meal.notes().stream()
                .map(note -> MealNoteRenderer.render(note, language))
                .flatMap(Optional::stream)
                .map(note -> new MealNoteResponse(note.key(), note.kind().name(), note.text(), note.biomarker(),
                        note.reportDate(), note.source()))
                .toList();
    }

    /** ATTENTION only for a LIMIT note; POSITIVE notes alone leave the meal NO_ATTENTION. */
    private static MealRiskLevel riskLevel(MealRecord meal, List<MealNoteResponse> notes) {
        if (meal.status() != MealAnalysisStatus.COMPLETED || meal.notesStatus() == MealRecord.NotesStatus.UNAVAILABLE) {
            return MealRiskLevel.UNKNOWN;
        }
        return notes.stream().anyMatch(note -> MealNotesTable.Kind.LIMIT.name().equals(note.kind()))
                ? MealRiskLevel.ATTENTION : MealRiskLevel.NO_ATTENTION;
    }
}
