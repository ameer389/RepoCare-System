package com.repocare.backend.ai.meal;

import java.util.Arrays;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * The fixed food categories the vision model may assign (shared/api-contracts/meal-analysis.md, Food Categories). The
 * model only names the category of a food as seen; meal notes are decided by the backend from these values.
 */
public enum FoodCategory {
    SUGARY_DRINK,
    SWEETS_DESSERT,
    DATES,
    FRIED_FOOD,
    PROCESSED_MEAT,
    RED_MEAT,
    POULTRY,
    FISH_SEAFOOD,
    EGGS,
    DAIRY,
    WHITE_RICE_REFINED_GRAINS,
    WHOLE_GRAINS,
    BREAD,
    LEGUMES,
    VEGETABLES,
    FRUIT,
    NUTS_SEEDS,
    SALTY_SNACKS,
    FAST_FOOD,
    UNSWEETENED_DRINK,
    OTHER;

    /** The enum name (case-insensitive), or {@link #OTHER} for null, blank, unknown or differently spelled values. */
    public static FoodCategory fromModel(String value) {
        if (value == null || value.isBlank() || value.length() > 40) {
            return OTHER;
        }
        try {
            return valueOf(value.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException unknown) {
            return OTHER;
        }
    }

    /**
     * The stored category: null when the field is missing or not a string (meals analyzed before categories existed),
     * {@link #OTHER} for a stored name this version no longer knows.
     */
    public static FoodCategory fromStored(Object value) {
        return value instanceof String text ? fromModel(text) : null;
    }

    /** "SUGARY_DRINK, SWEETS_DESSERT, …" for the prompt. */
    static String promptList() {
        return Arrays.stream(values()).map(Enum::name).collect(Collectors.joining(", "));
    }
}
