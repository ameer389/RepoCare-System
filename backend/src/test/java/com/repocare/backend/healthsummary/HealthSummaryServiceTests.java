package com.repocare.backend.healthsummary;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.repocare.backend.firebase.document.AttentionItemDocument;
import com.repocare.backend.firebase.document.BiomarkerHighlightDocument;
import com.repocare.backend.firebase.document.ConnectedDeviceSummaryDocument;
import com.repocare.backend.firebase.document.HealthAlertSummaryDocument;
import com.repocare.backend.firebase.document.HealthSummaryDocument;
import com.repocare.backend.firebase.document.ScoreBasisItemDocument;
import com.repocare.backend.firebase.document.ScoreHistoryItemDocument;
import com.repocare.backend.firebase.document.ValueComparator;
import com.repocare.backend.firebase.repository.HealthSummaryReadRepository;
import com.repocare.backend.healthsummary.dto.AttentionItemResponse;
import com.repocare.backend.healthsummary.dto.BiomarkerHighlightResponse;
import com.repocare.backend.healthsummary.dto.GetHealthSummaryResponse;
import com.repocare.backend.healthsummary.dto.ScoreBasisItemResponse;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.lang.reflect.RecordComponent;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class HealthSummaryServiceTests {

    private static final AuthenticatedFirebasePrincipal PRINCIPAL =
            new AuthenticatedFirebasePrincipal("uid-123", "user@example.com", "User", true);
    private static final LocalDate REPORT_DATE = LocalDate.parse("2026-06-20");

    private final HealthSummaryReadRepository repository = mock(HealthSummaryReadRepository.class);
    private final HealthSummaryService service = new HealthSummaryService(repository);

    @Test
    void getHealthSummaryPassesUidAndMapsStoredSummary() {
        when(repository.findByUid("uid-123")).thenReturn(Optional.of(summary()));

        GetHealthSummaryResponse response = service.getHealthSummary(PRINCIPAL);

        assertThat(response.healthScore()).isEqualTo(87);
        assertThat(response.scoreBasis()).containsExactly(
                new ScoreBasisItemResponse("BMI", "USED", 100, null, "PROFILE", null, null),
                new ScoreBasisItemResponse("LIPIDS", "USED", 100, null, "MEDICAL_REPORT", "rep-0", LocalDate.parse("2026-05-15")),
                new ScoreBasisItemResponse("GLUCOSE", "USED", 60, null, "MEDICAL_REPORT", "rep-1", REPORT_DATE));
        assertThat(response.overallStatus()).isEqualTo("ATTENTION");
        assertThat(response.attentionItems()).containsExactly(
                new AttentionItemResponse("MEDICAL_REPORT", "BLOOD_GLUCOSE", 1, "rep-1", REPORT_DATE));
        assertThat(response.latestSummary()).isEqualTo("Stored summary.");
        assertThat(response.latestReportId()).isEqualTo("rep-1");
        assertThat(response.latestReportDate()).isEqualTo(REPORT_DATE);
        assertThat(response.activeAlerts()).hasSize(1);
        assertThat(response.connectedDevices()).hasSize(1);
        assertThat(response.lastSensorSync()).isEqualTo(Instant.parse("2026-07-03T16:20:00Z"));
        assertThat(response.lastUpdated()).isEqualTo(Instant.parse("2026-07-03T17:30:00Z"));
        verify(repository).findByUid("uid-123");
    }

    @Test
    void storedComparatorsArePreservedAndMissingComparatorStaysNull() {
        when(repository.findByUid("uid-123")).thenReturn(Optional.of(summary()));

        GetHealthSummaryResponse response = service.getHealthSummary(PRINCIPAL);

        assertThat(response.latestBiomarkers()).containsExactly(
                new BiomarkerHighlightResponse("GLUCOSE_FASTING", "Fasting Blood Glucose", 104.0, "EQ", "mg/dL", "HIGH", "rep-1", REPORT_DATE),
                new BiomarkerHighlightResponse("EGFR", "Estimated Glomerular Filtration Rate", 60.0, "GT", "mL/min/1.73m2", "NORMAL", "rep-1", REPORT_DATE),
                new BiomarkerHighlightResponse("HDL_C", "HDL Cholesterol", null, null, "mg/dL", null, "rep-1", REPORT_DATE));
    }

    @Test
    void olderStoredDocumentWithoutNewFieldsMapsMissingListsToEmpty() {
        when(repository.findByUid("uid-123")).thenReturn(Optional.of(new HealthSummaryDocument(
                "uid-123", "uid-123", 82, null, "GOOD", null, "Older summary.", null, null,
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
    void getHealthSummaryReturnsContractEmptyStateWhenNoSummaryExists() {
        when(repository.findByUid("uid-123")).thenReturn(Optional.empty());

        GetHealthSummaryResponse response = service.getHealthSummary(PRINCIPAL);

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

    private HealthSummaryDocument summary() {
        return new HealthSummaryDocument(
                "uid-123",
                "uid-123",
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
