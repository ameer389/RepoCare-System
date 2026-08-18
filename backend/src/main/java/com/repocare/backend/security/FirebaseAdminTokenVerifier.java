package com.repocare.backend.security;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthException;
import com.google.firebase.auth.FirebaseToken;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("!test")
public class FirebaseAdminTokenVerifier implements FirebaseTokenVerifier {

    private final FirebaseAuth firebaseAuth;

    public FirebaseAdminTokenVerifier(FirebaseAuth firebaseAuth) {
        this.firebaseAuth = firebaseAuth;
    }

    @Override
    public AuthenticatedFirebasePrincipal verify(String idToken) {
        try {
            FirebaseToken token = firebaseAuth.verifyIdToken(idToken);
            return new AuthenticatedFirebasePrincipal(
                    token.getUid(),
                    token.getEmail(),
                    token.getName(),
                    token.isEmailVerified());
        } catch (FirebaseAuthException | IllegalArgumentException exception) {
            throw new FirebaseTokenVerificationException("Firebase ID token verification failed.", exception);
        }
    }
}
