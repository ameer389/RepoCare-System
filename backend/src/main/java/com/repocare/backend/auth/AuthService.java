package com.repocare.backend.auth;

import com.repocare.backend.auth.dto.CompleteRegistrationRequest;
import com.repocare.backend.auth.dto.CompleteRegistrationResponse;
import com.repocare.backend.auth.dto.CurrentUserResponse;
import com.repocare.backend.firebase.document.HealthProfileDocument;
import com.repocare.backend.firebase.document.UserDocument;
import com.repocare.backend.firebase.repository.RegistrationCompletionRepository;
import com.repocare.backend.firebase.repository.UserRepository;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final RegistrationCompletionRepository registrationCompletionRepository;

    public AuthService(
            UserRepository userRepository,
            RegistrationCompletionRepository registrationCompletionRepository
    ) {
        this.userRepository = userRepository;
        this.registrationCompletionRepository = registrationCompletionRepository;
    }

    public CurrentUserResponse getCurrentUser(AuthenticatedFirebasePrincipal principal) {
        return userRepository.findByUid(principal.uid())
                .map(userDocument -> toCurrentUserResponse(userDocument, principal))
                .orElseGet(() -> new CurrentUserResponse(
                        principal.uid(),
                        principal.email(),
                        principal.displayName(),
                        false));
    }

    public CompleteRegistrationResponse completeRegistration(
            AuthenticatedFirebasePrincipal principal,
            CompleteRegistrationRequest request
    ) {
        Instant now = Instant.now();
        UserDocument existingUser = userRepository.findByUid(principal.uid()).orElse(null);
        if (existingUser != null && Boolean.TRUE.equals(existingUser.getProfileCompleted())) {
            return new CompleteRegistrationResponse(true);
        }

        Instant createdAt = existingUser == null || existingUser.getCreatedAt() == null
                ? now
                : existingUser.getCreatedAt();
        String photoUrl = existingUser == null ? null : existingUser.getPhotoUrl();

        UserDocument userDocument = new UserDocument(
                principal.uid(),
                principal.email(),
                request.fullName(),
                photoUrl,
                true,
                createdAt,
                now);
        HealthProfileDocument healthProfileDocument = new HealthProfileDocument(
                principal.uid(),
                request.age(),
                request.gender(),
                request.heightCm(),
                request.weightKg(),
                emptyIfNull(request.chronicConditions()),
                emptyIfNull(request.healthGoals()),
                List.of(),
                List.of(),
                now);

        registrationCompletionRepository.completeRegistration(userDocument, healthProfileDocument);
        return new CompleteRegistrationResponse(true);
    }

    private CurrentUserResponse toCurrentUserResponse(
            UserDocument userDocument,
            AuthenticatedFirebasePrincipal principal
    ) {
        return new CurrentUserResponse(
                userDocument.getUid(),
                StringUtils.hasText(userDocument.getEmail()) ? userDocument.getEmail() : principal.email(),
                StringUtils.hasText(userDocument.getDisplayName())
                        ? userDocument.getDisplayName() : principal.displayName(),
                Boolean.TRUE.equals(userDocument.getProfileCompleted()));
    }

    private List<String> emptyIfNull(List<String> values) {
        if (values == null) {
            return List.of();
        }

        return values;
    }
}
