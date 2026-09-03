package com.repocare.backend.firebase.repository;

import com.repocare.backend.firebase.document.MedicalReportDocument;
import java.util.List;
import java.util.Optional;

public interface MedicalReportReadRepository {

    List<MedicalReportDocument> findByUidOrderByUploadedAtDesc(String uid);

    Optional<MedicalReportDocument> findByUidAndReportId(String uid, String reportId);

    Optional<MedicalReportDocument> findByFirestoreDocumentId(String firestoreDocumentId);
}
