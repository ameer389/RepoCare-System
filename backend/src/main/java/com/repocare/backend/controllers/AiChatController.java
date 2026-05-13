package com.repocare.backend.controllers;

import com.repocare.backend.dto.ApiResponse;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/ai-chat")
public class AiChatController {
    @PostMapping("/messages")
    public ApiResponse<String> sendMessage() {
        return ApiResponse.success("AI chat orchestration placeholder.");
    }
}

