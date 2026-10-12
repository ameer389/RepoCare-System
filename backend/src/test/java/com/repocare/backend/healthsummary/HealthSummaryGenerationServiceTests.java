package com.repocare.backend.healthsummary;

import static com.repocare.backend.healthsummary.HealthSummaryDocumentFixtures.alert;
import static com.repocare.backend.healthsummary.HealthSummaryDocumentFixtures.biomarker;
import static com.repocare.backend.healthsummary.HealthSummaryDocumentFixtures.cbcThreeFlags;
import static com.repocare.backend.healthsummary.HealthSummaryDocumentFixtures.glucoseNormal;
import static com.repocare.backend.healthsummary.HealthSummaryDocumentFixtures.lipidNormal;
import static com.repocare.backend.healthsummary.HealthSummaryDocumentFixtures.profile;
import static com.repocare.backend.healthsummary.HealthSummaryDocumentFixtures.report;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.repocare.backend.firebase.document.DetectedReportType;
import com.repocare.backend.firebase.document.HealthAlertDocument;
import com.repocare.backend.firebase.document.HealthSummaryDocument;
import com.repocare.backend.firebase.document.MedicalReportDocument;
import com.repocare.backend.firebase.document.ScoreHistoryItemDocument;
import com.repocare.backend.firebase.repository.HealthAlertReadRepository;
import com.repocare.backend.firebase.repository.HealthProfileRepository;
import com.repocare.backend.firebase.repository.HealthSummaryReadRepository;
import com.repocare.backend.firebase.repository.HealthSummaryWriteRepository;
import com.repocare.backend.firebase.repository.MedicalReportReadRepository;
import com.repocare.backend.healthsummary.dto.AttentionItemResponse;
import com.repocare.backend.healthsummary.dto.BiomarkerHighlightResponse;
import com.repocare.backend.healthsummary.dto.GetHealthSummaryResponse;
import com.repocare.backend.healthsummary.dto.HealthAlertSummaryResponse;
import com.repocare.backend.healthsummary.dto.ScoreBasisItemResponse;
import com.repocare.backend.healthsummary.history.ScoreHistory;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class HealthSummaryGenerationServiceTests {

    private static final String UID = "uid-s4";
    private static final Instant NOW = Instant.parse("2026-10-12T09:00:00Z");
    private static final LocalDate TODAY = LocalDate.parse("2026-10-12");

    private final HealthProfileRepository profiles = mock(HealthProfileRepository.class);
    private final MedicalReportReadRepository reports = mock(MedicalReportReadRepository.class);
    private final HealthAlertReadRepository alerts = mock(HealthAlertReadRepository.class);
    private final HealthSummaryReadRepository summaries = mock(HealthSummaryReadRepository.class);
    private final HealthSummaryWriteRepository writer = mock(HealthSummaryWriteRepository.class);

    @Test
    void s4ComputesScoreHundredAttentionCbcThreeEndToEndFromDocuments() {
        givenS4(alert(UID, "alert-cbc", "UNREAD", "rep-cbc", NOW.minusSeconds(60)));

        GetHealthSummaryResponse response = service(NOW).rebuild(UID);

        assertThat(response.healthScore()).isEqualTo(100);
        assertThat(response.scoreBasis()).containsExactly(
                new ScoreBasisItemResponse("BMI", "USED", 100, null, "PROFILE", null, null),
                new ScoreBasisItemResponse("LIPIDS", "USED", 100, null, "MEDICAL_REPORT", "rep-lipid", TODAY),
                new ScoreBasisItemResponse("GLUCOSE", "USED", 100, null, "MEDICAL_REPORT", "rep-glucose", TODAY));
        assertThat(response.overallStatus()).isEqualTo("ATTENTION");
        assertThat(response.attentionItems()).containsExactly(
                new AttentionItemResponse("MEDICAL_REPORT", "CBC", 3, "rep-cbc", TODAY));
        assertThat(response.latestSummary()).isEqualTo(
                "Your estimated Heart Health Score is 100/100. 3 results in your blood count (CBC) may need attention.");
        assertThat(response.latestReportId()).isEqualTo("rep-cbc");
        assertThat(response.latestReportDate()).isEqualTo(TODAY);
        assertThat(response.latestBiomarkers())
                .extracting(BiomarkerHighlightResponse::code, BiomarkerHighlightResponse::valueComparator,
                        BiomarkerHighlightResponse::flag)
                .containsExactly(
                        tuple("HGB", "EQ", "LOW"), tuple("WBC", "EQ", "HIGH"), tuple("PLT", "EQ", "HIGH"),
                        tuple("RBC", "EQ", "NORMAL"), tuple("HCT", "EQ", "NORMAL"));
        assertThat(response.activeAlerts()).containsExactly(new HealthAlertSummaryResponse(
                "alert-cbc", "Report results need attention",
                "Some results in your completed report are outside their provided reference ranges.", "MEDIUM",
                "MEDICAL_REPORT", "rep-cbc"));
        assertThat(response.connectedDevices()).isEmpty();
        assertThat(response.lastSensorSync()).isNull();
        assertThat(response.lastUpdated()).isEqualTo(NOW);

        HealthSummaryDocument persisted = persisted();
        assertThat(persisted.uid()).isEqualTo(UID);
        assertThat(persisted.firestoreDocumentId()).isEqualTo(UID);
        assertThat(persisted.scoreHistory()).containsExactly(
                new ScoreHistoryItemDocument(TODAY, 100, ScoreHistory.SCORE_VERSION));
        assertThat(HealthSummaryResponseMapper.toResponse(persisted)).isEqualTo(response);
    }

    @Test
    void readsAndWritesOnlyTheRequestedUid() {
        givenS4(alert(UID, "alert-cbc", "UNREAD", "rep-cbc", NOW));

        service(NOW).rebuild(UID);

        verify(profiles).findByUid(UID);
        verify(reports).findByUidOrderByUploadedAtDesc(UID);
        verify(alerts).findByUid(UID);
        verify(summaries).findByUid(UID);
        assertThat(persisted().uid()).isEqualTo(UID);
        verifyNoMoreInteractions(profiles, reports, alerts, summaries, writer);
    }

    @Test
    void nonCompletedReportsAreNotEvidenceOrLatestReport() {
        givenS4();
        MedicalReportDocument failedNewer = report(UID, "rep-failed", "FAILED", TODAY,
                NOW.minusSeconds(10), biomarker("HBA1C", DetectedReportType.BLOOD_GLUCOSE, 1, 9.0, "%", "HIGH"));
        MedicalReportDocument processing = report(UID, "rep-processing", "PROCESSING", TODAY,
                NOW.minusSeconds(5), biomarker("LDL_C", DetectedReportType.LIPID_PROFILE, 3, 250, "mg/dL", "HIGH"));
        when(reports.findByUidOrderByUploadedAtDesc(UID)).thenReturn(List.of(processing, failedNewer,
                cbcThreeFlags(UID, "rep-cbc", TODAY, NOW.minusSeconds(1800)),
                glucoseNormal(UID, "rep-glucose", TODAY, NOW.minusSeconds(3600)),
                lipidNormal(UID, "rep-lipid", TODAY, NOW.minusSeconds(5400))));

        GetHealthSummaryResponse response = service(NOW).rebuild(UID);

        assertThat(response.healthScore()).isEqualTo(100);
        assertThat(response.latestReportId()).isEqualTo("rep-cbc");
        assertThat(response.attentionItems()).containsExactly(
                new AttentionItemResponse("MEDICAL_REPORT", "CBC", 3, "rep-cbc", TODAY));
    }

    @Test
    void s1EmptyProfileAndNoReportsProducesContractEmptyStatePersistedWithLastUpdated() {
        when(profiles.findByUid(UID)).thenReturn(Optional.empty());
        when(reports.findByUidOrderByUploadedAtDesc(UID)).thenReturn(List.of());
        when(alerts.findByUid(UID)).thenReturn(List.of());
        when(summaries.findByUid(UID)).thenReturn(Optional.empty());

        GetHealthSummaryResponse response = service(NOW).rebuild(UID);

        GetHealthSummaryResponse empty = HealthSummaryResponseMapper.emptyState();
        assertThat(response).isEqualTo(new GetHealthSummaryResponse(empty.healthScore(), empty.scoreBasis(),
                empty.overallStatus(), empty.attentionItems(), empty.latestSummary(), empty.latestReportId(),
                empty.latestReportDate(), empty.latestBiomarkers(), empty.activeAlerts(), empty.connectedDevices(),
                empty.lastSensorSync(), NOW));
        HealthSummaryDocument persisted = persisted();
        assertThat(persisted.lastUpdated()).isEqualTo(NOW);
        assertThat(persisted.scoreHistory()).isEmpty();
        assertThat(persisted.activeAlerts()).isEmpty();
    }

    @Test
    void activeAlertsAreUnreadOrReadOnlyInRepositoryOrder() {
        givenS4(
                alert(UID, "alert-unread", "UNREAD", "rep-cbc", NOW.minusSeconds(10)),
                alert(UID, "alert-dismissed", "DISMISSED", "rep-x", NOW.minusSeconds(20)),
                alert(UID, "alert-read", "READ", "rep-y", NOW.minusSeconds(30)),
                alert(UID, "alert-unknown", "ARCHIVED", "rep-z", NOW.minusSeconds(40)),
                alert(UID, "alert-null", null, "rep-w", NOW.minusSeconds(50)));

        GetHealthSummaryResponse response = service(NOW).rebuild(UID);

        assertThat(response.activeAlerts()).extracting(HealthAlertSummaryResponse::alertId)
                .containsExactly("alert-unread", "alert-read");
    }

    @Test
    void s13DismissedAlertLeavesActiveAlertsWhileStatusStaysAttention() {
        givenS4(alert(UID, "alert-cbc", "DISMISSED", "rep-cbc", NOW.minusSeconds(60)));

        GetHealthSummaryResponse response = service(NOW).rebuild(UID);

        assertThat(response.activeAlerts()).isEmpty();
        assertThat(response.overallStatus()).isEqualTo("ATTENTION");
        assertThat(response.attentionItems()).containsExactly(
                new AttentionItemResponse("MEDICAL_REPORT", "CBC", 3, "rep-cbc", TODAY));
    }

    @Test
    void historyAddsTodayAfterOlderDays() {
        givenS4();
        givenPreviousHistory(new ScoreHistoryItemDocument(TODAY.minusDays(1), 90, ScoreHistory.SCORE_VERSION));

        service(NOW).rebuild(UID);

        assertThat(persisted().scoreHistory()).containsExactly(
                new ScoreHistoryItemDocument(TODAY.minusDays(1), 90, ScoreHistory.SCORE_VERSION),
                new ScoreHistoryItemDocument(TODAY, 100, ScoreHistory.SCORE_VERSION));
    }

    @Test
    void historyReplacesTodaysItemOnSameDayRecalculation() {
        givenS4();
        givenPreviousHistory(new ScoreHistoryItemDocument(TODAY, 77, ScoreHistory.SCORE_VERSION));

        service(NOW).rebuild(UID);

        assertThat(persisted().scoreHistory()).containsExactly(
                new ScoreHistoryItemDocument(TODAY, 100, ScoreHistory.SCORE_VERSION));
    }

    @Test
    void historyRemovesTodayWhenScoreBecomesNullAndKeepsOlderDays() {
        givenS4();
        when(profiles.findByUid(UID)).thenReturn(Optional.empty());
        givenPreviousHistory(
                new ScoreHistoryItemDocument(TODAY.minusDays(1), 90, ScoreHistory.SCORE_VERSION),
                new ScoreHistoryItemDocument(TODAY, 100, ScoreHistory.SCORE_VERSION));

        GetHealthSummaryResponse response = service(NOW).rebuild(UID);

        assertThat(response.healthScore()).isNull();
        assertThat(persisted().scoreHistory()).containsExactly(
                new ScoreHistoryItemDocument(TODAY.minusDays(1), 90, ScoreHistory.SCORE_VERSION));
    }

    @Test
    void historyDayUsesRiyadhCalendar() {
        givenS4();
        givenPreviousHistory();

        service(Instant.parse("2026-10-11T21:00:00Z")).rebuild(UID);
        service(Instant.parse("2026-10-11T20:59:59Z")).rebuild(UID);

        ArgumentCaptor<HealthSummaryDocument> captor = ArgumentCaptor.forClass(HealthSummaryDocument.class);
        verify(writer, times(2)).replace(captor.capture());
        assertThat(captor.getAllValues().get(0).scoreHistory()).extracting(ScoreHistoryItemDocument::date)
                .containsExactly(LocalDate.parse("2026-10-12"));
        assertThat(captor.getAllValues().get(1).scoreHistory()).extracting(ScoreHistoryItemDocument::date)
                .containsExactly(LocalDate.parse("2026-10-11"));
    }

    /** Kit S4: default profile, LIPID_NORMAL, GLUCOSE_NORMAL, CBC_3_FLAGS uploaded today in that order. */
    private void givenS4(HealthAlertDocument... activeAlerts) {
        when(profiles.findByUid(UID)).thenReturn(Optional.of(profile(UID)));
        when(reports.findByUidOrderByUploadedAtDesc(UID)).thenReturn(List.of(
                cbcThreeFlags(UID, "rep-cbc", TODAY, NOW.minusSeconds(1800)),
                glucoseNormal(UID, "rep-glucose", TODAY, NOW.minusSeconds(3600)),
                lipidNormal(UID, "rep-lipid", TODAY, NOW.minusSeconds(5400))));
        when(alerts.findByUid(UID)).thenReturn(List.of(activeAlerts));
        when(summaries.findByUid(UID)).thenReturn(Optional.empty());
    }

    private void givenPreviousHistory(ScoreHistoryItemDocument... items) {
        when(summaries.findByUid(UID)).thenReturn(Optional.of(new HealthSummaryDocument(UID, UID, null, List.of(),
                "INCOMPLETE", List.of(), "Previous.", null, null, List.of(), List.of(), List.of(), null,
                List.of(items), NOW.minusSeconds(86_400))));
    }

    private HealthSummaryDocument persisted() {
        ArgumentCaptor<HealthSummaryDocument> captor = ArgumentCaptor.forClass(HealthSummaryDocument.class);
        verify(writer).replace(captor.capture());
        return captor.getValue();
    }

    private HealthSummaryGenerationService service(Instant now) {
        return new HealthSummaryGenerationService(profiles, reports, alerts, summaries, writer,
                Clock.fixed(now, ZoneOffset.UTC));
    }
}
