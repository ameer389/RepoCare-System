package com.repocare.app.core.firebase;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

public class FirebaseAuthTokenProvider {
    public void getIdToken(TokenCallback callback) {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) {
            callback.onError("No authenticated Firebase user.");
            return;
        }

        user.getIdToken(false)
                .addOnSuccessListener(result -> callback.onToken(result.getToken()))
                .addOnFailureListener(error -> callback.onError(error.getMessage()));
    }

    public interface TokenCallback {
        void onToken(String token);

        void onError(String message);
    }
}

