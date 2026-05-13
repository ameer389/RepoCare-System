package com.repocare.backend.controllers;

import com.repocare.backend.dto.ApiResponse;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/hardware")
public class HardwareController {
    @PostMapping("/readings")
    public ApiResponse<String> ingestReading() {
        return ApiResponse.success("Hardware reading ingestion placeholder.");
    }
}

