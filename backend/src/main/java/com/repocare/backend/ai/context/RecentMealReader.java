package com.repocare.backend.ai.context;

import java.util.List;
import java.util.Optional;

/** Chat's read of the user's analyzed meals. Implemented by Meal Analysis; UID-scoped. */
public interface RecentMealReader {

    int RECENT_DAYS = 7;
    int MAX_RECENT_MEALS = 10;

    /** COMPLETED meals from the last {@link #RECENT_DAYS} days, newest first, at most {@link #MAX_RECENT_MEALS}. */
    List<MealContext> recentMeals(String uid);

    /** One owned COMPLETED meal, or empty for a missing, foreign or failed meal. */
    Optional<MealContext> meal(String uid, String mealId);
}
