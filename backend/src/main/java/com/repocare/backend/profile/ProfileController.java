package com.repocare.backend.profile;

import com.repocare.backend.common.response.ApiResponse;
import com.repocare.backend.profile.dto.GetProfileResponse;
import com.repocare.backend.profile.dto.UpdateProfileRequest;
import com.repocare.backend.profile.dto.UpdateProfileResponse;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/profile")
public class ProfileController {

    private final ProfileService profileService;

    public ProfileController(ProfileService profileService) {
        this.profileService = profileService;
    }

    @GetMapping
    ResponseEntity<ApiResponse<GetProfileResponse>> getProfile(
            @AuthenticationPrincipal AuthenticatedFirebasePrincipal principal
    ) {
        GetProfileResponse profile = profileService.getProfile(principal);
        return ResponseEntity.ok(ApiResponse.success("Profile retrieved successfully.", profile));
    }

    @PutMapping
    ResponseEntity<ApiResponse<UpdateProfileResponse>> updateProfile(
            @AuthenticationPrincipal AuthenticatedFirebasePrincipal principal,
            @Valid @RequestBody UpdateProfileRequest request
    ) {
        UpdateProfileResponse profile = profileService.updateProfile(principal, request);
        return ResponseEntity.ok(ApiResponse.success(profile.message(), profile));
    }
}
