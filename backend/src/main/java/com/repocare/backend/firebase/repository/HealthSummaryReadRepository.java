package com.repocare.backend.firebase.repository;

import com.repocare.backend.firebase.document.HealthSummaryDocument;
import java.util.Optional;

public interface HealthSummaryReadRepository {

    Optional<HealthSummaryDocument> findByUid(String uid);
}
