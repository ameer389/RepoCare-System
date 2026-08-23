package com.repocare.backend.firebase.repository;

import com.repocare.backend.firebase.document.ReportInsightDocument;
import java.util.Optional;

public interface ReportInsightReadRepository {

    Optional<ReportInsightDocument> findByUidAndReportId(String uid, String reportId);
}
