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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.repocare.backend.firebase.document.BiomarkerDocument;
import com.repocare.backend.firebase.document.DetectedReportType;
import com.repocare.backend.firebase.document.HealthAlertDocument;
import com.repocare.backend.firebase.document.HealthSummaryDocument;
import com.repocare.backend.firebase.document.MedicalReportDocument;
import com.repocare.backend.firebase.document.ReferenceRule;
import com.repocare.backend.firebase.document.ReferenceSource;
import com.repocare.backend.firebase.document.ValueComparator;
import com.repocare.backend.firebase.document.ScoreHistoryItemDocument;
import com.repocare.backend.firebase.document.DeviceDocument;
import com.repocare.backend.firebase.repository.DeviceReadRepository;
import com.repocare.backend.firebase.repository.HealthAlertReadRepository;
import com.repocare.backend.firebase.repository.HealthProfileRepository;
import com.repocare.backend.firebase.repository.HealthSummaryWriteRepository;
import com.repocare.backend.firebase.repository.MedicalReportReadRepository;
import com.repocare.backend.healthsummary.dto.AttentionItemResponse;
import com.repocare.backend.healthsummary.dto.BiomarkerHighlightResponse;
import com.repocare.backend.healthsummary.dto.ConnectedDeviceSummaryResponse;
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

class HealthSummaryGenerationServiceTests {

    private static final String UID = "uid-s4";
    private static final Instant NOW = Instant.parse("2026-10-12T09:00:00Z");
    private static final LocalDate TODAY = LocalDate.parse("2026-10-12");

    private final HealthProfileRepository profiles = mock(HealthProfileRepository.class);
    private final MedicalReportReadRepository reports = mock(MedicalReportReadRepository.class);
    private final HealthAlertReadRepository alerts = mock(HealthAlertReadRepository.class);
    // Unstubbed, this mock returns an empty device list, so existing scenarios keep connectedDevices = [].
    private final DeviceReadRepository devices = mock(DeviceReadRepository.class);
    private final HealthSummaryWriteRepository writer = mock(HealthSummaryWriteRepository.class);
    /** The stored scoreHistory as the write transaction sees it (HS-2). */
    private final TransactionalSummaryWriter transaction = TransactionalSummaryWriter.stub(writer);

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
        assertThat(persisted().uid()).isEqualTo(UID);
        verifyNoMoreInteractions(profiles, reports, alerts, writer);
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
        givenPreviousHistory();
        service(Instant.parse("2026-10-11T20:59:59Z")).rebuild(UID);

        verify(writer, times(2)).replaceMergingScoreHistory(any(), any());
        assertThat(transaction.written.get(0).scoreHistory()).extracting(ScoreHistoryItemDocument::date)
                .containsExactly(LocalDate.parse("2026-10-12"));
        assertThat(transaction.written.get(1).scoreHistory()).extracting(ScoreHistoryItemDocument::date)
                .containsExactly(LocalDate.parse("2026-10-11"));
    }

    @Test
    void rebuildsOnEitherSideOfRiyadhMidnightKeepBothDaysWhateverOrderTheyWriteIn() {
        // HS-2: the day D run (23:59:59 Riyadh) commits after the day D+1 run (00:00:01 Riyadh). The history is
        // merged inside the write transaction, so neither day's item is lost.
        givenS4();
        givenPreviousHistory(new ScoreHistoryItemDocument(LocalDate.parse("2026-10-10"), 90,
                ScoreHistory.SCORE_VERSION));

        service(Instant.parse("2026-10-11T21:00:01Z")).rebuild(UID);
        GetHealthSummaryResponse lateDayD = service(Instant.parse("2026-10-11T20:59:59Z")).rebuild(UID);

        assertThat(transaction.stored).extracting(ScoreHistoryItemDocument::date).containsExactly(
                LocalDate.parse("2026-10-10"), LocalDate.parse("2026-10-11"), LocalDate.parse("2026-10-12"));
        assertThat(lateDayD.lastUpdated()).isEqualTo(Instant.parse("2026-10-11T20:59:59Z"));
    }

    @Test
    void goodWordingDoesNotSayProvidedWhenFlagsComeFromBuiltInBandsOrTrustedFallback() {
        // HS-1: built-in lipid bands (referenceSource NONE, no range) and a trusted fallback glucose range.
        DetectedReportType lipid = DetectedReportType.LIPID_PROFILE;
        when(profiles.findByUid(UID)).thenReturn(Optional.of(profile(UID)));
        when(reports.findByUidOrderByUploadedAtDesc(UID)).thenReturn(List.of(
                report(UID, "rep-glucose", "COMPLETED", TODAY, NOW.minusSeconds(3600),
                        new BiomarkerDocument("HBA1C", "HbA1c", DetectedReportType.BLOOD_GLUCOSE, 5.4,
                                ValueComparator.EQ, "%", 4.0, 5.6, ReferenceRule.RANGE,
                                ReferenceSource.TRUSTED_FALLBACK, null, "NORMAL", 1)),
                report(UID, "rep-lipid", "COMPLETED", TODAY, NOW.minusSeconds(5400),
                        band("TOTAL_CHOLESTEROL", lipid, 1, 180), band("HDL_C", lipid, 2, 55),
                        band("LDL_C", lipid, 3, 100), band("TRIGLYCERIDES", lipid, 4, 120))));
        when(alerts.findByUid(UID)).thenReturn(List.of());

        GetHealthSummaryResponse response = service(NOW).rebuild(UID);

        assertThat(response.overallStatus()).isEqualTo("GOOD");
        assertThat(response.latestSummary()).isEqualTo(
                "Your estimated Heart Health Score is 100/100. Your recent results are within their reference ranges.");
        assertThat(response.latestSummary()).doesNotContain("provided");
    }

    private static BiomarkerDocument band(String code, DetectedReportType panel, int order, double value) {
        return new BiomarkerDocument(code, code + " name", panel, value, ValueComparator.EQ, "mg/dL", null, null,
                ReferenceRule.NONE, ReferenceSource.NONE, null, "NORMAL", order);
    }

    @Test
    void noDevicesKeepsConnectedDevicesEmptyAndLastSensorSyncNull() {
        givenS4();
        when(devices.findByUidOrderByUpdatedAtDesc(UID)).thenReturn(List.of());

        GetHealthSummaryResponse response = service(NOW).rebuild(UID);

        assertThat(response.connectedDevices()).isEmpty();
        assertThat(response.lastSensorSync()).isNull();
        assertThat(persisted().connectedDevices()).isEmpty();
        verify(devices).findByUidOrderByUpdatedAtDesc(UID);
    }

    @Test
    void connectedDevicesKeepsOnlyConnectedSyncedAndLowBatteryStatuses() {
        givenS4();
        when(devices.findByUidOrderByUpdatedAtDesc(UID)).thenReturn(List.of(
                device("dev-connected", "CONNECTED", NOW.minusSeconds(100)),
                device("dev-synced", "SYNCED", NOW.minusSeconds(200)),
                device("dev-low", "LOW_BATTERY", NOW.minusSeconds(300)),
                device("dev-disconnected", "DISCONNECTED", NOW.minusSeconds(400)),
                device("dev-unknown", "UNKNOWN", NOW.minusSeconds(500)),
                device("dev-null-status", null, NOW.minusSeconds(600))));

        GetHealthSummaryResponse response = service(NOW).rebuild(UID);

        assertThat(response.connectedDevices())
                .extracting(ConnectedDeviceSummaryResponse::deviceId, ConnectedDeviceSummaryResponse::status)
                .containsExactly(
                        tuple("dev-connected", "CONNECTED"),
                        tuple("dev-synced", "SYNCED"),
                        tuple("dev-low", "LOW_BATTERY"));
    }

    @Test
    void connectedDevicesAreOrderedByLastSyncAtDescendingWithNeverSyncedLast() {
        givenS4();
        Instant older = NOW.minusSeconds(7200);
        Instant newest = NOW.minusSeconds(60);
        // Repository order (updatedAt desc) deliberately differs from the expected lastSyncAt order.
        when(devices.findByUidOrderByUpdatedAtDesc(UID)).thenReturn(List.of(
                device("dev-never", "CONNECTED", null),
                device("dev-older", "SYNCED", older),
                device("dev-newest", "SYNCED", newest)));

        GetHealthSummaryResponse response = service(NOW).rebuild(UID);

        assertThat(response.connectedDevices()).containsExactly(
                new ConnectedDeviceSummaryResponse("dev-newest", "Device dev-newest", newest, "SYNCED"),
                new ConnectedDeviceSummaryResponse("dev-older", "Device dev-older", older, "SYNCED"),
                new ConnectedDeviceSummaryResponse("dev-never", "Device dev-never", null, "CONNECTED"));
        assertThat(persisted().connectedDevices())
                .extracting(device -> device.deviceId())
                .containsExactly("dev-newest", "dev-older", "dev-never");
    }

    @Test
    void lastSensorSyncIsTheLatestSyncAmongConnectedDevicesOnly() {
        givenS4();
        Instant latestConnected = NOW.minusSeconds(600);
        when(devices.findByUidOrderByUpdatedAtDesc(UID)).thenReturn(List.of(
                // Newest sync of all, but DISCONNECTED, so it must not count.
                device("dev-disconnected", "DISCONNECTED", NOW.minusSeconds(10)),
                device("dev-a", "SYNCED", NOW.minusSeconds(3600)),
                device("dev-b", "LOW_BATTERY", latestConnected),
                device("dev-never", "CONNECTED", null)));

        GetHealthSummaryResponse response = service(NOW).rebuild(UID);

        assertThat(response.lastSensorSync()).isEqualTo(latestConnected);
        assertThat(persisted().lastSensorSync()).isEqualTo(latestConnected);
    }

    @Test
    void lastSensorSyncIsNullWhenNoConnectedDeviceHasSynced() {
        givenS4();
        when(devices.findByUidOrderByUpdatedAtDesc(UID)).thenReturn(List.of(
                device("dev-new", "CONNECTED", null),
                device("dev-off", "DISCONNECTED", NOW.minusSeconds(60))));

        GetHealthSummaryResponse response = service(NOW).rebuild(UID);

        assertThat(response.connectedDevices()).extracting(ConnectedDeviceSummaryResponse::deviceId)
                .containsExactly("dev-new");
        assertThat(response.lastSensorSync()).isNull();
    }

    @Test
    void devicesNeverChangeScoreStatusAttentionItemsOrSummaryText() {
        givenS4();
        GetHealthSummaryResponse withoutDevices = service(NOW).rebuild(UID);

        when(devices.findByUidOrderByUpdatedAtDesc(UID)).thenReturn(List.of(
                device("dev-low", "LOW_BATTERY", NOW.minusSeconds(86_400 * 30L)),
                device("dev-off", "DISCONNECTED", NOW.minusSeconds(86_400 * 30L)),
                device("dev-unknown", "UNKNOWN", null)));
        GetHealthSummaryResponse withDevices = service(NOW).rebuild(UID);

        assertThat(withDevices.connectedDevices()).hasSize(1);
        assertThat(withDevices.healthScore()).isEqualTo(withoutDevices.healthScore()).isEqualTo(100);
        assertThat(withDevices.scoreBasis()).isEqualTo(withoutDevices.scoreBasis());
        assertThat(withDevices.overallStatus()).isEqualTo(withoutDevices.overallStatus());
        assertThat(withDevices.attentionItems()).isEqualTo(withoutDevices.attentionItems());
        assertThat(withDevices.latestSummary()).isEqualTo(withoutDevices.latestSummary());
        assertThat(withDevices.activeAlerts()).isEqualTo(withoutDevices.activeAlerts());
    }

    @Test
    void devicesWithoutReportsOrProfileStayIncompleteWithNoAttentionItems() {
        when(profiles.findByUid(UID)).thenReturn(Optional.empty());
        when(reports.findByUidOrderByUploadedAtDesc(UID)).thenReturn(List.of());
        when(alerts.findByUid(UID)).thenReturn(List.of());
        when(devices.findByUidOrderByUpdatedAtDesc(UID)).thenReturn(List.of(
                device("dev-low", "LOW_BATTERY", NOW.minusSeconds(60))));

        GetHealthSummaryResponse response = service(NOW).rebuild(UID);

        assertThat(response.healthScore()).isNull();
        assertThat(response.overallStatus()).isEqualTo("INCOMPLETE");
        assertThat(response.attentionItems()).isEmpty();
        assertThat(response.connectedDevices()).extracting(ConnectedDeviceSummaryResponse::deviceId)
                .containsExactly("dev-low");
    }

    private static DeviceDocument device(String deviceId, String status, Instant lastSyncAt) {
        return new DeviceDocument(deviceId, UID, deviceId, "Device " + deviceId, "REPOCARE_BAND", "FLUTTER_BLE",
                null, status, 80, lastSyncAt, NOW.minusSeconds(86_400 * 60L), NOW.minusSeconds(30));
    }

    /** Kit S4: default profile, LIPID_NORMAL, GLUCOSE_NORMAL, CBC_3_FLAGS uploaded today in that order. */
    private void givenS4(HealthAlertDocument... activeAlerts) {
        when(profiles.findByUid(UID)).thenReturn(Optional.of(profile(UID)));
        when(reports.findByUidOrderByUploadedAtDesc(UID)).thenReturn(List.of(
                cbcThreeFlags(UID, "rep-cbc", TODAY, NOW.minusSeconds(1800)),
                glucoseNormal(UID, "rep-glucose", TODAY, NOW.minusSeconds(3600)),
                lipidNormal(UID, "rep-lipid", TODAY, NOW.minusSeconds(5400))));
        when(alerts.findByUid(UID)).thenReturn(List.of(activeAlerts));
    }

    /** The history stored when the write transaction reads it. */
    private void givenPreviousHistory(ScoreHistoryItemDocument... items) {
        transaction.stored = List.of(items);
    }

    private HealthSummaryDocument persisted() {
        verify(writer).replaceMergingScoreHistory(any(), any());
        return transaction.written.get(0);
    }

    private HealthSummaryGenerationService service(Instant now) {
        return new HealthSummaryGenerationService(profiles, reports, alerts, devices, writer,
                Clock.fixed(now, ZoneOffset.UTC));
    }
}
