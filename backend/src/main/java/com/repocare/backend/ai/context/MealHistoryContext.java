package com.repocare.backend.ai.context;

import java.util.List;

/** The user's recent analyzed meals for chat, newest first (at most 10, last 7 days), or one requested owned meal. */
public record MealHistoryContext(List<MealContext> meals, boolean singleMeal) {

    public MealHistoryContext {
        meals = meals == null ? List.of() : List.copyOf(meals);
    }
}
