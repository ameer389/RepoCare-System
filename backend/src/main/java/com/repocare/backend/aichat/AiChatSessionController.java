package com.repocare.backend.aichat;

import com.repocare.backend.aichat.dto.ChatSessionResponse;
import com.repocare.backend.aichat.dto.CreateChatSessionRequest;
import com.repocare.backend.aichat.dto.GetChatSessionsResponse;
import com.repocare.backend.aichat.dto.SendChatMessageRequest;
import com.repocare.backend.aichat.dto.SendChatMessageResponse;
import com.repocare.backend.common.response.ApiResponse;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/ai-chat/sessions")
public class AiChatSessionController {

    private final AiChatSessionService aiChatSessionService;
    private final AiChatMessageService aiChatMessageService;

    public AiChatSessionController(AiChatSessionService aiChatSessionService, AiChatMessageService aiChatMessageService) {
        this.aiChatSessionService = aiChatSessionService;
        this.aiChatMessageService = aiChatMessageService;
    }

    @PostMapping("/{sessionId}/messages")
    ResponseEntity<ApiResponse<SendChatMessageResponse>> sendMessage(
            @AuthenticationPrincipal AuthenticatedFirebasePrincipal principal,
            @PathVariable String sessionId,
            @Valid @RequestBody SendChatMessageRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.success("Assistant response generated successfully.",
                aiChatMessageService.sendMessage(principal, sessionId, request)));
    }

    @PostMapping
    ResponseEntity<ApiResponse<ChatSessionResponse>> createSession(
            @AuthenticationPrincipal AuthenticatedFirebasePrincipal principal,
            @Valid @RequestBody(required = false) CreateChatSessionRequest request
    ) {
        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(ApiResponse.success(
                        "Chat session created successfully.",
                        aiChatSessionService.createSession(principal, request)));
    }

    @GetMapping
    ResponseEntity<ApiResponse<GetChatSessionsResponse>> getSessions(
            @AuthenticationPrincipal AuthenticatedFirebasePrincipal principal
    ) {
        return ResponseEntity.ok(ApiResponse.success(
                "Chat sessions retrieved successfully.",
                aiChatSessionService.getSessions(principal)));
    }

    @GetMapping("/{sessionId}")
    ResponseEntity<ApiResponse<ChatSessionResponse>> getSession(
            @AuthenticationPrincipal AuthenticatedFirebasePrincipal principal,
            @PathVariable String sessionId
    ) {
        return ResponseEntity.ok(ApiResponse.success(
                "Chat session retrieved successfully.",
                aiChatSessionService.getSession(principal, sessionId)));
    }

    @DeleteMapping("/{sessionId}")
    ResponseEntity<ApiResponse<Void>> deleteSession(
            @AuthenticationPrincipal AuthenticatedFirebasePrincipal principal,
            @PathVariable String sessionId
    ) {
        aiChatSessionService.deleteSession(principal, sessionId);
        return ResponseEntity.ok(ApiResponse.success("Chat session deleted successfully.", null));
    }
}
