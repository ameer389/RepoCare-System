package com.repocare.backend.controllers;

import com.repocare.backend.dto.ApiResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/trends")
public class TrendsController {
    @GetMapping
    public ApiResponse<String> trends() {
        return ApiResponse.success("Health trends placeholder.");
    }
}

