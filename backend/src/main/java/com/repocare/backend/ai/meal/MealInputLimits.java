package com.repocare.backend.ai.meal;

/** The one definition of the optional meal text limits, used by the request validation and the analyzer. */
public final class MealInputLimits {

    public static final int MAX_MEAL_NAME_LENGTH = 200;
    public static final int MAX_NOTES_LENGTH = 2000;

    private MealInputLimits() {
    }
}
