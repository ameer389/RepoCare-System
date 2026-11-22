package com.repocare.backend.meal;

import com.repocare.backend.meal.dto.MealAnalysisResponse;
import java.util.List;
import java.util.Optional;

interface MealStore {

    void storeImage(String path, byte[] image, String mediaType);

    void deleteImage(String path);

    void save(String uid, String imagePath, MealAnalysisResponse meal);

    List<MealAnalysisResponse> list(String uid);

    Optional<OwnedMeal> find(String uid, String mealId);

    void delete(String mealId);

    record OwnedMeal(MealAnalysisResponse response, String imagePath) {
    }
}
