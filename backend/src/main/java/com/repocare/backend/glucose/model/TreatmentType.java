package com.repocare.backend.glucose.model;

/**
 * Normalized treatment category, chosen by the provider adapter from the source label (which is kept separately as
 * {@code sourceEventType}).
 *
 * <p>{@link #CARBOHYDRATE} means carbohydrates were ENTERED. It is not evidence that a meal was eaten, and
 * {@link #MEAL_BOLUS} is only the source label of a bolus, not proof of a meal either.
 */
public enum TreatmentType {
    CARBOHYDRATE,
    MEAL_BOLUS,
    CORRECTION_BOLUS,
    /** A bolus the source does not label as meal or correction. */
    BOLUS,
    OTHER;

    public boolean isBolus() {
        return this == MEAL_BOLUS || this == CORRECTION_BOLUS || this == BOLUS;
    }
}
