package com.repocare.backend.meal;

import java.util.List;
import java.util.Optional;

interface MealStore {

    void storeImage(String path, byte[] image, String mediaType);

    void deleteImage(String path);

    void save(String uid, String imagePath, MealRecord meal);

    /** Every readable meal of the user, newest first (the GET /meals query; also chat's meal history read). */
    List<MealRecord> list(String uid);

    Optional<OwnedMeal> find(String uid, String mealId);

    void delete(String mealId);

    record OwnedMeal(MealRecord meal, String imagePath) {
    }
}
