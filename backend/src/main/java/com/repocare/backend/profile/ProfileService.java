package com.repocare.backend.profile;

import com.repocare.backend.common.exception.ResourceNotFoundException;
import com.repocare.backend.firebase.document.HealthProfileDocument;
import com.repocare.backend.firebase.document.UserDocument;
import com.repocare.backend.firebase.repository.HealthProfileRepository;
import com.repocare.backend.firebase.repository.ProfileUpdateRepository;
import com.repocare.backend.firebase.repository.UserRepository;
import com.repocare.backend.profile.dto.GetProfileResponse;
import com.repocare.backend.profile.dto.UpdateProfileRequest;
import com.repocare.backend.profile.dto.UpdateProfileResponse;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class ProfileService {

    private final UserRepository userRepository;
    private final HealthProfileRepository healthProfileRepository;
    private final ProfileUpdateRepository profileUpdateRepository;

    public ProfileService(
            UserRepository userRepository,
            HealthProfileRepository healthProfileRepository,
            ProfileUpdateRepository profileUpdateRepository
    ) {
        this.userRepository = userRepository;
        this.healthProfileRepository = healthProfileRepository;
        this.profileUpdateRepository = profileUpdateRepository;
    }

    public GetProfileResponse getProfile(AuthenticatedFirebasePrincipal principal) {
        UserDocument userDocument = userRepository.findByUid(principal.uid())
                .filter(user -> Boolean.TRUE.equals(user.getProfileCompleted()))
                .orElseThrow(() -> new ResourceNotFoundException("Profile not found."));
        HealthProfileDocument healthProfileDocument = healthProfileRepository.findByUid(principal.uid())
                .orElseThrow(() -> new ResourceNotFoundException("Profile not found."));

        return new GetProfileResponse(
                userDocument.getUid(),
                userDocument.getEmail(),
                userDocument.getDisplayName(),
                healthProfileDocument.getAge(),
                healthProfileDocument.getGender(),
                healthProfileDocument.getHeightCm(),
                healthProfileDocument.getWeightKg(),
                emptyIfNull(healthProfileDocument.getChronicConditions()),
                emptyIfNull(healthProfileDocument.getHealthGoals()),
                emptyIfNull(healthProfileDocument.getAllergies()),
                emptyIfNull(healthProfileDocument.getMedications()));
    }

    public UpdateProfileResponse updateProfile(
            AuthenticatedFirebasePrincipal principal,
            UpdateProfileRequest request
    ) {
        UserDocument existingUser = userRepository.findByUid(principal.uid())
                .filter(user -> Boolean.TRUE.equals(user.getProfileCompleted()))
                .orElseThrow(() -> new ResourceNotFoundException("Profile not found."));
        HealthProfileDocument existingHealthProfile = healthProfileRepository.findByUid(principal.uid())
                .orElseThrow(() -> new ResourceNotFoundException("Profile not found."));
        Instant updatedAt = Instant.now();

        UserDocument userDocument = new UserDocument(
                existingUser.getUid(),
                existingUser.getEmail(),
                request.fullName(),
                existingUser.getPhotoUrl(),
                existingUser.getProfileCompleted(),
                existingUser.getCreatedAt(),
                updatedAt);
        HealthProfileDocument healthProfileDocument = new HealthProfileDocument(
                existingHealthProfile.getUid(),
                request.age(),
                request.gender(),
                request.heightCm(),
                request.weightKg(),
                request.chronicConditions() == null
                        ? existingHealthProfile.getChronicConditions()
                        : request.chronicConditions(),
                request.healthGoals() == null
                        ? existingHealthProfile.getHealthGoals()
                        : request.healthGoals(),
                request.allergies() == null
                        ? existingHealthProfile.getAllergies()
                        : request.allergies(),
                request.medications() == null
                        ? existingHealthProfile.getMedications()
                        : request.medications(),
                updatedAt);

        profileUpdateRepository.updateProfile(userDocument, healthProfileDocument);
        String message = "Profile updated successfully.";
        return new UpdateProfileResponse(true, message, updatedAt.toString());
    }

    private List<String> emptyIfNull(List<String> values) {
        if (values == null) {
            return List.of();
        }

        return values;
    }
}
