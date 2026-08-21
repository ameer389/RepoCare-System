package com.repocare.backend.firebase.repository;

import com.repocare.backend.firebase.document.HealthProfileDocument;
import com.repocare.backend.firebase.document.UserDocument;

public interface RegistrationCompletionRepository {

    void completeRegistration(UserDocument userDocument, HealthProfileDocument healthProfileDocument);
}
