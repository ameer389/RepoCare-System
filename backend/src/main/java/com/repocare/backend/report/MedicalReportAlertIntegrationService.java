package com.repocare.backend.report;

import com.repocare.backend.alert.HealthAlertCreationRequest;
import com.repocare.backend.alert.HealthAlertService;
import com.repocare.backend.firebase.document.BiomarkerDocument;
import com.repocare.backend.firebase.repository.MedicalReportReadRepository;
import java.util.List;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Service
public class MedicalReportAlertIntegrationService {

    static final String SOURCE_TYPE = "MEDICAL_REPORT";
    static final String ABNORMAL_BIOMARKER = "ABNORMAL_BIOMARKER";
    static final String REPORT_PROCESSING_FAILED = "REPORT_PROCESSING_FAILED";
    static final String REPORT_UNSUPPORTED = "REPORT_UNSUPPORTED";

    private static final Logger LOGGER = LoggerFactory.getLogger(MedicalReportAlertIntegrationService.class);

    private final HealthAlertService healthAlertService;
    private final MedicalReportReadRepository medicalReportReadRepository;

    public MedicalReportAlertIntegrationService(
            HealthAlertService healthAlertService,
            MedicalReportReadRepository medicalReportReadRepository
    ) {
        this.healthAlertService = healthAlertService;
        this.medicalReportReadRepository = medicalReportReadRepository;
    }

    public void reconcileCompleted(String uid, String reportId, List<BiomarkerDocument> biomarkers) {
        runBestEffort("COMPLETED", reportId, () -> {
            long abnormalCount = countDistinctAbnormalCodes(biomarkers);
            if (abnormalCount == 0) {
                healthAlertService.deleteBySourceExceptReasonCodes(uid, SOURCE_TYPE, reportId, Set.of());
                return;
            }

            healthAlertService.deleteBySourceExceptReasonCodes(
                    uid, SOURCE_TYPE, reportId, Set.of(ABNORMAL_BIOMARKER));
            healthAlertService.createIfAbsent(new HealthAlertCreationRequest(
                    uid,
                    ABNORMAL_BIOMARKER,
                    "Medical report needs attention",
                    abnormalMessage(abnormalCount),
                    abnormalCount >= 4 ? "HIGH" : "MEDIUM",
                    SOURCE_TYPE,
                    reportId));
            removeIfReportDeleted(uid, reportId);
        });
    }

    public void reconcileFailed(String uid, String reportId) {
        runBestEffort("FAILED", reportId, () -> {
            healthAlertService.deleteBySourceExceptReasonCodes(uid, SOURCE_TYPE, reportId, Set.of());
            healthAlertService.createIfAbsent(new HealthAlertCreationRequest(
                    uid,
                    REPORT_PROCESSING_FAILED,
                    "Report processing failed",
                    "We couldn't process this medical report. You can try again.",
                    "MEDIUM",
                    SOURCE_TYPE,
                    reportId));
            removeIfReportDeleted(uid, reportId);
        });
    }

    public void reconcileUnsupported(String uid, String reportId) {
        reconcileSingleAlert(
                "UNSUPPORTED",
                uid,
                reportId,
                REPORT_UNSUPPORTED,
                "Report type not supported",
                "This medical report does not contain a supported report type.",
                "LOW");
    }

    public void clearForRetry(String uid, String reportId) {
        clearAll("RETRY", uid, reportId);
    }

    public void clearForDeletedReport(String uid, String reportId) {
        healthAlertService.deleteBySourceExceptReasonCodes(uid, SOURCE_TYPE, reportId, Set.of());
    }

    long countDistinctAbnormalCodes(List<BiomarkerDocument> biomarkers) {
        if (biomarkers == null) {
            return 0;
        }
        return biomarkers.stream()
                .filter(biomarker -> biomarker != null && StringUtils.hasText(biomarker.code()))
                .filter(biomarker -> "LOW".equals(biomarker.flag()) || "HIGH".equals(biomarker.flag()))
                .map(BiomarkerDocument::code)
                .distinct()
                .count();
    }

    private void reconcileSingleAlert(
            String finalState,
            String uid,
            String reportId,
            String reasonCode,
            String title,
            String message,
            String severity
    ) {
        runBestEffort(finalState, reportId, () -> {
            healthAlertService.deleteBySourceExceptReasonCodes(uid, SOURCE_TYPE, reportId, Set.of(reasonCode));
            healthAlertService.createIfAbsent(new HealthAlertCreationRequest(
                    uid, reasonCode, title, message, severity, SOURCE_TYPE, reportId));
            removeIfReportDeleted(uid, reportId);
        });
    }

    /**
     * A report deleted while its attempt was finishing must not keep an alert: delete clears alerts before and after
     * removing the report document, and this check covers an alert created after the second clear.
     */
    private void removeIfReportDeleted(String uid, String reportId) {
        if (medicalReportReadRepository.findByUidAndReportId(uid, reportId).isEmpty()) {
            healthAlertService.deleteBySourceExceptReasonCodes(uid, SOURCE_TYPE, reportId, Set.of());
        }
    }

    private void clearAll(String operation, String uid, String reportId) {
        runBestEffort(operation, reportId, () -> healthAlertService.deleteBySourceExceptReasonCodes(
                uid, SOURCE_TYPE, reportId, Set.of()));
    }

    private void runBestEffort(String operation, String reportId, Runnable action) {
        try {
            action.run();
        } catch (RuntimeException exception) {
            LOGGER.warn("Health Alert integration failed for medical report {} during {}.", reportId, operation);
        }
    }

    private String abnormalMessage(long abnormalCount) {
        if (abnormalCount == 1) {
            return "1 result in this report is outside its reference range.";
        }
        return abnormalCount + " results in this report are outside their reference ranges.";
    }
}
