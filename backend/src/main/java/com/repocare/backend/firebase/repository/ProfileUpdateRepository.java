package com.repocare.backend.firebase.repository;

import com.repocare.backend.firebase.document.HealthProfileDocument;
import com.repocare.backend.firebase.document.UserDocument;

public interface ProfileUpdateRepository {

    void updateProfile(UserDocument userDocument, HealthProfileDocument healthProfileDocument);
}
