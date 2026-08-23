package com.repocare.backend.firebase.repository;

import com.repocare.backend.firebase.document.HealthAlertDocument;
import java.util.List;

public interface HealthAlertReadRepository {

    List<HealthAlertDocument> findByUid(String uid);
}
