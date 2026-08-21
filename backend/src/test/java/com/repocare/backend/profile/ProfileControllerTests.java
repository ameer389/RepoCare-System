package com.repocare.backend.profile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.repocare.backend.common.response.ApiResponse;
import com.repocare.backend.profile.dto.GetProfileResponse;
import com.repocare.backend.profile.dto.UpdateProfileRequest;
import com.repocare.backend.profile.dto.UpdateProfileResponse;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

class ProfileControllerTests {

    private final ProfileService profileService = mock(ProfileService.class);
    private final ProfileController profileController = new ProfileController(profileService);

    @Test
    void getProfileDelegatesToProfileService() {
        AuthenticatedFirebasePrincipal principal = new AuthenticatedFirebasePrincipal(
                "uid-123",
                "user@example.com",
                "Test User",
                true);
        GetProfileResponse profileResponse = new GetProfileResponse(
                "uid-123",
                "user@example.com",
                "Test User",
                30,
                "FEMALE",
                165.0,
                60.0,
                List.of(),
                List.of("IMPROVE_SLEEP"),
                List.of(),
                List.of());
        when(profileService.getProfile(principal)).thenReturn(profileResponse);

        ResponseEntity<ApiResponse<GetProfileResponse>> response = profileController.getProfile(principal);

        assertThat(response.getStatusCode().is2xxSuccessful()).isTrue();
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().success()).isTrue();
        assertThat(response.getBody().message()).isEqualTo("Profile retrieved successfully.");
        assertThat(response.getBody().data()).isSameAs(profileResponse);
        verify(profileService).getProfile(principal);
    }

    @Test
    void updateProfileDelegatesToProfileService() {
        AuthenticatedFirebasePrincipal principal = new AuthenticatedFirebasePrincipal(
                "uid-123",
                "user@example.com",
                "Test User",
                true);
        UpdateProfileRequest request = new UpdateProfileRequest(
                "Updated User",
                31,
                "FEMALE",
                166.0,
                61.0,
                List.of(),
                List.of("IMPROVE_SLEEP"),
                List.of(),
                List.of());
        UpdateProfileResponse profileResponse = new UpdateProfileResponse(
                true,
                "Profile updated successfully.",
                "2026-08-21T10:20:30Z");
        when(profileService.updateProfile(principal, request)).thenReturn(profileResponse);

        ResponseEntity<ApiResponse<UpdateProfileResponse>> response = profileController.updateProfile(principal, request);

        assertThat(response.getStatusCode().is2xxSuccessful()).isTrue();
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().success()).isTrue();
        assertThat(response.getBody().message()).isEqualTo("Profile updated successfully.");
        assertThat(response.getBody().data()).isSameAs(profileResponse);
        verify(profileService).updateProfile(principal, request);
    }
}
