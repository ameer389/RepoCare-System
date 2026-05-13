package com.repocare.backend.controllers;

import com.repocare.backend.dto.ApiResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/profile")
public class ProfileController {
    @GetMapping
    public ApiResponse<String> profile() {
        return ApiResponse.success("Health profile placeholder.");
    }
}

