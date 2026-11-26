package com.repocare.backend.healthsummary;

import static com.repocare.backend.healthsummary.HealthSummaryDocumentFixtures.alert;
import static com.repocare.backend.healthsummary.HealthSummaryDocumentFixtures.cbcThreeFlags;
import static com.repocare.backend.healthsummary.HealthSummaryDocumentFixtures.glucoseNormal;
import static com.repocare.backend.healthsummary.HealthSummaryDocumentFixtures.lipidNormal;
import static com.repocare.backend.healthsummary.HealthSummaryDocumentFixtures.profile;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.repocare.backend.firebase.FirestorePersistenceException;
import com.repocare.backend.firebase.document.AttentionItemDocument;
import com.repocare.backend.firebase.document.BiomarkerHighlightDocument;
import com.repocare.backend.firebase.document.ConnectedDeviceSummaryDocument;
import com.repocare.backend.firebase.document.HealthAlertSummaryDocument;
import com.repocare.backend.firebase.document.HealthSummaryDocument;
import com.repocare.backend.firebase.document.MedicalReportDocument;
import com.repocare.backend.firebase.document.ScoreBasisItemDocument;
import com.repocare.backend.firebase.document.ScoreHistoryItemDocument;
import com.repocare.backend.firebase.document.ValueComparator;
import com.repocare.backend.firebase.repository.DeviceReadRepository;
import com.repocare.backend.firebase.repository.HealthAlertReadRepository;
import com.repocare.backend.firebase.repository.HealthProfileRepository;
import com.repocare.backend.firebase.repository.HealthSummaryReadRepository;
import com.repocare.backend.firebase.repository.HealthSummaryWriteRepository;
import com.repocare.backend.firebase.repository.MedicalReportReadRepository;
import com.repocare.backend.healthsummary.dto.BiomarkerHighlightResponse;
import com.repocare.backend.healthsummary.dto.GetHealthSummaryResponse;
import com.repocare.backend.healthsummary.dto.ScoreBasisItemResponse;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.lang.reflect.RecordComponent;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

@ExtendWith(OutputCaptureExtension.class)
class HealthSummaryServiceTests {

    private static final String UID = "uid-123";
    private static final AuthenticatedFirebasePrincipal PRINCIPAL =
            new AuthenticatedFirebasePrincipal(UID, "user@example.com", "User", true);
    private static final Instant NOW = Instant.parse("2026-10-12T09:00:00Z");
    private static final LocalDate TODAY = LocalDate.parse("2026-10-12");
    private static final LocalDate REPORT_DATE = LocalDate.parse("2026-06-20");
    private static final String SENSITIVE_MESSAGE = "SENTINEL HbA1c 7.239581 for rep-secret";

    private final HealthProfileRepository profiles = mock(HealthProfileRepository.class);
    private final MedicalReportReadRepository reports = mock(MedicalReportReadRepository.class);
    private final HealthAlertReadRepository alerts = mock(HealthAlertReadRepository.class);
    private final HealthSummaryReadRepository summaries = mock(HealthSummaryReadRepository.class);
    private final HealthSummaryWriteRepository writer = mock(HealthSummaryWriteRepository.class);
    private final HealthSummaryService service = new HealthSummaryService(
            new HealthSummaryGenerationService(profiles, reports, alerts, mock(DeviceReadRepository.class), writer,
                    Clock.fixed(NOW, ZoneOffset.UTC)),
            summaries);

    @Test
    void successReturnsTheComputedSnapshotForTheAuthenticatedUid() {
        givenS4Sources();

        GetHealthSummaryResponse response = service.getHealthSummary(PRINCIPAL);

        assertThat(response.healthScore()).isEqualTo(100);
        assertThat(response.overallStatus()).isEqualTo("ATTENTION");
        assertThat(response.lastUpdated()).isEqualTo(NOW);
        verify(writer).replaceMergingScoreHistory(any(), any());
        verify(summaries, never()).findByUid(UID);
    }

    @Test
    void computeFailureReturnsPreviousSnapshotUnchangedAndWritesNothing() {
        givenS4Sources();
        when(profiles.findByUid(UID)).thenThrow(new FirestorePersistenceException(SENSITIVE_MESSAGE));
        when(summaries.findByUid(UID)).thenReturn(Optional.of(previousSnapshot()));

        GetHealthSummaryResponse response = service.getHealthSummary(PRINCIPAL);

        assertThat(response).isEqualTo(HealthSummaryResponseMapper.toResponse(previousSnapshot()));
        assertThat(response.lastUpdated()).isEqualTo(Instant.parse("2026-07-03T17:30:00Z"));
        verify(writer, never()).replaceMergingScoreHistory(any(), any());
    }

    @Test
    void computeFailureFromMalformedSourceWithoutSnapshotReturnsEmptyStateAndWritesNothing() {
        givenS4Sources();
        when(reports.findByUidOrderByUploadedAtDesc(UID)).thenReturn(Collections.singletonList(
                (MedicalReportDocument) null));

        GetHealthSummaryResponse response = service.getHealthSummary(PRINCIPAL);

        assertThat(response).isEqualTo(HealthSummaryResponseMapper.emptyState());
        assertThat(response.lastUpdated()).isNull();
        verify(writer, never()).replaceMergingScoreHistory(any(), any());
    }

    @Test
    void persistFailureReturnsPreviousSnapshot() {
        givenS4Sources();
        when(summaries.findByUid(UID)).thenReturn(Optional.of(previousSnapshot()));
        doThrow(new FirestorePersistenceException("Failed to write health summary.")).when(writer)
                .replaceMergingScoreHistory(any(), any());

        GetHealthSummaryResponse response = service.getHealthSummary(PRINCIPAL);

        assertThat(response).isEqualTo(HealthSummaryResponseMapper.toResponse(previousSnapshot()));
        verify(writer, times(1)).replaceMergingScoreHistory(any(), any());
    }

    @Test
    void persistFailureWithoutSnapshotReturnsEmptyState() {
        givenS4Sources();
        doThrow(new FirestorePersistenceException("Failed to write health summary.")).when(writer)
                .replaceMergingScoreHistory(any(), any());

        GetHealthSummaryResponse response = service.getHealthSummary(PRINCIPAL);

        assertThat(response).isEqualTo(HealthSummaryResponseMapper.emptyState());
    }

    @Test
    void snapshotReadFailureAfterComputeFailurePropagates() {
        givenS4Sources();
        when(profiles.findByUid(UID)).thenThrow(new IllegalStateException("compute"));
        when(summaries.findByUid(UID)).thenThrow(new FirestorePersistenceException("Failed to read health summary."));

        assertThatThrownBy(() -> service.getHealthSummary(PRINCIPAL))
                .isInstanceOf(FirestorePersistenceException.class);
        verify(writer, never()).replaceMergingScoreHistory(any(), any());
    }

    @Test
    void failureLogsWarnWithExceptionClassAndOriginButNeverTheMessage(CapturedOutput output) {
        givenS4Sources();
        IllegalStateException failure = new IllegalStateException(SENSITIVE_MESSAGE);
        failure.setStackTrace(new StackTraceElement[] {
                new StackTraceElement("com.repocare.backend.healthsummary.score.HeartHealthScoreCalculator",
                        "calculate", "HeartHealthScoreCalculator.java", 42),
                new StackTraceElement("com.repocare.backend.healthsummary.HealthSummaryGenerationService",
                        "rebuild", "HealthSummaryGenerationService.java", 110)});
        // thenAnswer, not thenThrow: Mockito rewrites the stack trace of exceptions passed to thenThrow.
        when(profiles.findByUid(UID)).thenAnswer(invocation -> {
            throw failure;
        });

        service.getHealthSummary(PRINCIPAL);

        assertThat(output.getOut()).containsPattern("WARN .*Health Summary rebuild failed; returning last persisted "
                + "snapshot\\. exception=java\\.lang\\.IllegalStateException "
                + "origin=com\\.repocare\\.backend\\.healthsummary\\.score\\.HeartHealthScoreCalculator\\.calculate:42");
        assertThat(output.getAll()).doesNotContain("SENTINEL", "7.239581", "rep-secret");
    }

    @Test
    void failureFromRealCodeLogsItsFirstFrame(CapturedOutput output) {
        givenS4Sources();
        when(reports.findByUidOrderByUploadedAtDesc(UID)).thenReturn(Collections.singletonList(
                (MedicalReportDocument) null));

        service.getHealthSummary(PRINCIPAL);

        assertThat(output.getOut()).containsPattern(
                "exception=java\\.lang\\.NullPointerException origin=\\S+\\.\\S+:\\d+");
        assertThat(output.getOut()).doesNotContain("origin=unknown");
    }

    @Test
    void originIsUnknownWithoutStackTrace() {
        RuntimeException exception = new RuntimeException(SENSITIVE_MESSAGE);
        exception.setStackTrace(new StackTraceElement[0]);

        assertThat(HealthSummaryService.origin(exception)).isEqualTo("unknown");
    }

    @Test
    void storedComparatorsArePreservedAndMissingComparatorStaysNullOnFallback() {
        givenS4Sources();
        doThrow(new FirestorePersistenceException("write")).when(writer).replaceMergingScoreHistory(any(), any());
        when(summaries.findByUid(UID)).thenReturn(Optional.of(previousSnapshot()));

        GetHealthSummaryResponse response = service.getHealthSummary(PRINCIPAL);

        assertThat(response.latestBiomarkers()).containsExactly(
                new BiomarkerHighlightResponse("GLUCOSE_FASTING", "Fasting Blood Glucose", 104.0, "EQ", "mg/dL", "HIGH", "rep-1", REPORT_DATE),
                new BiomarkerHighlightResponse("EGFR", "Estimated Glomerular Filtration Rate", 60.0, "GT", "mL/min/1.73m2", "NORMAL", "rep-1", REPORT_DATE),
                new BiomarkerHighlightResponse("HDL_C", "HDL Cholesterol", null, null, "mg/dL", null, "rep-1", REPORT_DATE));
    }

    @Test
    void olderStoredDocumentWithoutNewFieldsMapsMissingListsToEmptyOnFallback() {
        givenS4Sources();
        doThrow(new FirestorePersistenceException("write")).when(writer).replaceMergingScoreHistory(any(), any());
        when(summaries.findByUid(UID)).thenReturn(Optional.of(new HealthSummaryDocument(
                UID, UID, 82, null, "GOOD", null, "Older summary.", null, null,
                null, null, null, null, null, Instant.parse("2026-07-03T17:30:00Z"))));

        GetHealthSummaryResponse response = service.getHealthSummary(PRINCIPAL);

        assertThat(response.healthScore()).isEqualTo(82);
        assertThat(response.scoreBasis()).isEmpty();
        assertThat(response.attentionItems()).isEmpty();
        assertThat(response.latestBiomarkers()).isEmpty();
        assertThat(response.activeAlerts()).isEmpty();
        assertThat(response.connectedDevices()).isEmpty();
    }

    @Test
    void emptyStateMatchesTheContract() {
        GetHealthSummaryResponse response = HealthSummaryResponseMapper.emptyState();

        assertThat(response.healthScore()).isNull();
        assertThat(response.scoreBasis()).containsExactly(
                new ScoreBasisItemResponse("BMI", "UNAVAILABLE", null, "MISSING_PROFILE_DATA", null, null, null),
                new ScoreBasisItemResponse("LIPIDS", "UNAVAILABLE", null, "MISSING_PROFILE_DATA", null, null, null),
                new ScoreBasisItemResponse("GLUCOSE", "UNAVAILABLE", null, "MISSING_PROFILE_DATA", null, null, null));
        assertThat(response.overallStatus()).isEqualTo("INCOMPLETE");
        assertThat(response.attentionItems()).isEmpty();
        assertThat(response.latestSummary()).isEqualTo(
                "Not enough recent health data is available yet to generate a complete health summary. "
                        + "Add your age, height, and weight to your profile to calculate your Heart Health Score.");
        assertThat(response.latestReportId()).isNull();
        assertThat(response.latestReportDate()).isNull();
        assertThat(response.latestBiomarkers()).isEmpty();
        assertThat(response.activeAlerts()).isEmpty();
        assertThat(response.connectedDevices()).isEmpty();
        assertThat(response.lastSensorSync()).isNull();
        assertThat(response.lastUpdated()).isNull();
    }

    @Test
    void responseDoesNotExposeScoreHistoryOrScoreVersion() {
        assertThat(Arrays.stream(GetHealthSummaryResponse.class.getRecordComponents()).map(RecordComponent::getName))
                .doesNotContain("scoreHistory", "scoreVersion", "uid", "firestoreDocumentId");
    }

    private void givenS4Sources() {
        when(profiles.findByUid(UID)).thenReturn(Optional.of(profile(UID)));
        when(reports.findByUidOrderByUploadedAtDesc(UID)).thenReturn(List.of(
                cbcThreeFlags(UID, "rep-cbc", TODAY, NOW.minusSeconds(1800)),
                glucoseNormal(UID, "rep-glucose", TODAY, NOW.minusSeconds(3600)),
                lipidNormal(UID, "rep-lipid", TODAY, NOW.minusSeconds(5400))));
        when(alerts.findByUid(UID)).thenReturn(List.of(alert(UID, "alert-cbc", "UNREAD", "rep-cbc", NOW)));
        when(summaries.findByUid(UID)).thenReturn(Optional.empty());
        TransactionalSummaryWriter.stub(writer);
    }

    private static HealthSummaryDocument previousSnapshot() {
        return new HealthSummaryDocument(
                UID,
                UID,
                87,
                List.of(
                        new ScoreBasisItemDocument("BMI", "USED", 100, null, "PROFILE", null, null),
                        new ScoreBasisItemDocument("LIPIDS", "USED", 100, null, "MEDICAL_REPORT", "rep-0", LocalDate.parse("2026-05-15")),
                        new ScoreBasisItemDocument("GLUCOSE", "USED", 60, null, "MEDICAL_REPORT", "rep-1", REPORT_DATE)),
                "ATTENTION",
                List.of(new AttentionItemDocument("MEDICAL_REPORT", "BLOOD_GLUCOSE", 1, "rep-1", REPORT_DATE)),
                "Stored summary.",
                "rep-1",
                REPORT_DATE,
                List.of(
                        new BiomarkerHighlightDocument("GLUCOSE_FASTING", "Fasting Blood Glucose", 104.0,
                                ValueComparator.EQ, "mg/dL", "HIGH", "rep-1", REPORT_DATE),
                        new BiomarkerHighlightDocument("EGFR", "Estimated Glomerular Filtration Rate", 60.0,
                                ValueComparator.GT, "mL/min/1.73m2", "NORMAL", "rep-1", REPORT_DATE),
                        new BiomarkerHighlightDocument("HDL_C", "HDL Cholesterol", null,
                                null, "mg/dL", null, "rep-1", REPORT_DATE)),
                List.of(new HealthAlertSummaryDocument(
                        "alert-1", "Glucose needs attention", "Message", "MEDIUM", "MEDICAL_REPORT", "rep-1")),
                List.of(new ConnectedDeviceSummaryDocument(
                        "dev-1", "Oximeter Sensor", Instant.parse("2026-07-03T16:20:00Z"), "SYNCED")),
                Instant.parse("2026-07-03T16:20:00Z"),
                List.of(new ScoreHistoryItemDocument(LocalDate.parse("2026-07-03"), 87, "REPOCARE_HS_V1")),
                Instant.parse("2026-07-03T17:30:00Z"));
    }
}
