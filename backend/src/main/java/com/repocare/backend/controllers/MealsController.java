package com.repocare.backend.controllers;

import com.repocare.backend.dto.ApiResponse;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/meals")
public class MealsController {
    @PostMapping("/analyze")
    public ApiResponse<String> analyzeMeal() {
        return ApiResponse.success("Meal analysis placeholder.");
    }
}

