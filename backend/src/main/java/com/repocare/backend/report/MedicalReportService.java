package com.repocare.backend.report;

import com.repocare.backend.common.exception.ResourceNotFoundException;
import com.repocare.backend.firebase.document.BiomarkerDocument;
import com.repocare.backend.firebase.document.MedicalReportDocument;
import com.repocare.backend.firebase.repository.MedicalReportReadRepository;
import com.repocare.backend.report.dto.BiomarkerResponse;
import com.repocare.backend.report.dto.GetMedicalReportResponse;
import com.repocare.backend.report.dto.GetMedicalReportsResponse;
import com.repocare.backend.report.dto.MedicalReportSummaryResponse;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class MedicalReportService {

    private final MedicalReportReadRepository medicalReportReadRepository;

    public MedicalReportService(MedicalReportReadRepository medicalReportReadRepository) {
        this.medicalReportReadRepository = medicalReportReadRepository;
    }

    public GetMedicalReportsResponse getReports(AuthenticatedFirebasePrincipal principal) {
        List<MedicalReportSummaryResponse> reports = medicalReportReadRepository
                .findByUidOrderByUploadedAtDesc(principal.uid())
                .stream()
                .map(this::toSummaryResponse)
                .toList();
        return new GetMedicalReportsResponse(reports);
    }

    public GetMedicalReportResponse getReport(AuthenticatedFirebasePrincipal principal, String reportId) {
        MedicalReportDocument report = medicalReportReadRepository.findByUidAndReportId(principal.uid(), reportId)
                .orElseThrow(() -> new ResourceNotFoundException("Medical report not found."));
        return toDetailResponse(report);
    }

    private MedicalReportSummaryResponse toSummaryResponse(MedicalReportDocument report) {
        return new MedicalReportSummaryResponse(
                report.reportId(),
                report.reportName(),
                report.reportType(),
                report.status(),
                report.reportDate(),
                report.uploadedAt());
    }

    private GetMedicalReportResponse toDetailResponse(MedicalReportDocument report) {
        return new GetMedicalReportResponse(
                report.reportId(),
                report.reportName(),
                report.reportType(),
                report.status(),
                report.reportDate(),
                report.uploadedAt(),
                report.processedAt(),
                report.biomarkers() == null ? List.of() : report.biomarkers().stream()
                        .sorted(Comparator.comparing(BiomarkerDocument::order, Comparator.nullsLast(Integer::compareTo)))
                        .map(this::toBiomarkerResponse)
                        .toList());
    }

    private BiomarkerResponse toBiomarkerResponse(BiomarkerDocument biomarker) {
        return new BiomarkerResponse(
                biomarker.displayName(),
                biomarker.code(),
                biomarker.value(),
                biomarker.unit(),
                biomarker.referenceMin(),
                biomarker.referenceMax(),
                biomarker.flag());
    }
}
