package com.repocare.backend.ai.context;

import java.time.LocalDate;
import java.util.List;

/**
 * One analyzed meal for chat: its id, date (Asia/Riyadh), the user's meal name, the stored food categories and the
 * stored meal note keys. Never the image, food names, the AI nutrition summary or any other AI free text.
 */
public record MealContext(String mealId, LocalDate date, String mealName, List<String> categories,
        List<MealNoteContext> notes) {

    public MealContext {
        categories = categories == null ? List.of() : List.copyOf(categories);
        notes = notes == null ? List.of() : List.copyOf(notes);
    }
}
