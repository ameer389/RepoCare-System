package com.repocare.backend.controllers;

import com.repocare.backend.dto.ApiResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/reminders")
public class RemindersController {
    @GetMapping
    public ApiResponse<String> reminders() {
        return ApiResponse.success("Reminder generation placeholder.");
    }
}

