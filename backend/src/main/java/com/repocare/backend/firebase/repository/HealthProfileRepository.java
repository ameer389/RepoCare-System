package com.repocare.backend.firebase.repository;

import com.repocare.backend.firebase.document.HealthProfileDocument;
import java.util.Optional;

public interface HealthProfileRepository {

    Optional<HealthProfileDocument> findByUid(String uid);

    boolean existsByUid(String uid);

    HealthProfileDocument save(HealthProfileDocument healthProfileDocument);
}
