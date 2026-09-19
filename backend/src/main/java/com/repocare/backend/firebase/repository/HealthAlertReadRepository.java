package com.repocare.backend.firebase.repository;

import com.repocare.backend.firebase.document.HealthAlertDocument;
import java.util.List;
import java.util.Optional;

public interface HealthAlertReadRepository {

    List<HealthAlertDocument> findByUid(String uid);

    Optional<HealthAlertDocument> findByUidAndAlertId(String uid, String alertId);
}
