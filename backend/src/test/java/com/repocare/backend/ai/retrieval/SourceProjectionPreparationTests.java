package com.repocare.backend.ai.retrieval;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.repocare.backend.ai.AiProviderException;
import com.repocare.backend.ai.context.*;
import com.repocare.backend.ai.response.ResponseContext;
import com.repocare.backend.ai.response.SourceProjection;
import com.repocare.backend.common.exception.ResourceNotFoundException;
import com.repocare.backend.firebase.document.ContextReferenceDocument;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class SourceProjectionPreparationTests {
    private static final AuthenticatedFirebasePrincipal OWNER = new AuthenticatedFirebasePrincipal("owner-uid", null, null, true);
    private static final Instant T0 = Instant.parse("2026-11-24T09:00:00Z");
    private final PersonalContextRetrievalService personal = mock(PersonalContextRetrievalService.class);
    private final ResponseContextPreparationService preparation = new ResponseContextPreparationService(personal, new ObjectMapper());

    @Test
    void bandProjectionUsesOnlyNewestValidReadingAndNotesASkippedNewerOne() {
        var readings = List.of(
                new SensorReadingContext("heartRate", 190.0, "bpm", "SUSPECT", "DEVICE-SENTINEL", T0),
                new SensorReadingContext("heartRate", 74.0, "bpm", "VALID", "DEVICE-SENTINEL", T0.minusSeconds(120)),
                new SensorReadingContext("spo2", 97.0, "percent", "VALID", "DEVICE-SENTINEL", T0),
                new SensorReadingContext("bodyTemperature", 50.0, "celsius", "INVALID", "DEVICE-SENTINEL", T0),
                new SensorReadingContext("bodyTemperature", 33.5, "fahrenheit", "VALID", "DEVICE-SENTINEL", T0),
                new SensorReadingContext("glucose", 120.0, "mg/dL", "VALID", "DEVICE-SENTINEL", T0));

        var p = prepare("What are my latest band readings from DEVICE-SENTINEL?", band(readings)).orElseThrow();

        assertThat(p.kind()).isEqualTo(SourceProjection.Kind.BAND_READINGS);
        assertThat(p.readings()).containsExactly(new SourceProjection.BandReading("heartRate", 74.0, T0.minusSeconds(120)),
                new SourceProjection.BandReading("spo2", 97.0, T0));
        // SUSPECT/INVALID never shown; a wrong unit is not a reading of that type; non-band types are never projected.
        assertThat(p.unreliableTypes()).containsExactly("heartRate");
        assertThat(p.minimizedQuestion()).doesNotContain("DEVICE-SENTINEL", "owner-uid");
        assertThat(p.language().answerLanguage()).isEqualTo(ResponseContext.AnswerLanguage.EN);
        assertThat(p.localReferences().values()).containsExactly(
                new ContextReferenceDocument("SENSOR_READING", "latestSensorReadings", "Latest sensor readings"));
    }

    @Test
    void bandProjectionWithOnlyUnreliableReadingsIsEmpty() {
        var p = prepare("وش آخر قراءات السوار حقي؟ نبضي طبيعي؟", band(List.of(
                new SensorReadingContext("heartRate", 190.0, "bpm", "SUSPECT", null, T0)))).orElseThrow();
        assertThat(p.empty()).isTrue();
        assertThat(p.unreliableTypes()).isEmpty();
        assertThat(p.localReferences()).isEmpty();
        assertThat(p.language().answerLanguage()).isEqualTo(ResponseContext.AnswerLanguage.AR);
    }

    @Test
    void alertProjectionKeepsLatestFiveActiveAlertsNewestFirst() {
        var alerts = new ArrayList<HealthAlertContext>();
        for (int i = 0; i < 7; i++) alerts.add(new HealthAlertContext("alert-" + i, "Title " + i, "Message " + i, "MEDIUM",
                "MEDICAL_REPORT", "rep-" + i, i == 6 ? "DISMISSED" : "UNREAD", T0.plusSeconds(i * 60L), "ABNORMAL_BIOMARKER",
                LocalDate.of(2026, 11, 1 + i)));
        var p = prepare("عندي تنبيهات صحية؟", RetrievedPersonalContext.available("HEALTH_ALERT", "healthAlerts",
                "Active health alerts", alerts)).orElseThrow();

        assertThat(p.kind()).isEqualTo(SourceProjection.Kind.HEALTH_ALERTS);
        assertThat(p.alerts()).extracting(SourceProjection.AlertItem::title)
                .containsExactly("Title 5", "Title 4", "Title 3", "Title 2", "Title 1");
        assertThat(p.alerts().get(0).reportDate()).isEqualTo(LocalDate.of(2026, 11, 6));
        assertThat(p.language().answerLanguage()).isEqualTo(ResponseContext.AnswerLanguage.AR);
    }

    @Test
    void oneAttachedAlertIsProjectedAndItsIdentifiersAreRedactedFromTheQuestion() {
        var alert = new HealthAlertContext("alert-77", "T", "M", "HIGH", "MEDICAL_REPORT", "rep-77", "READ", T0);
        var p = prepare("What does alert-77 for rep-77 mean?", RetrievedPersonalContext.available("HEALTH_ALERT", "alert-77", "T", alert))
                .orElseThrow();
        assertThat(p.alerts()).hasSize(1);
        assertThat(p.minimizedQuestion()).doesNotContain("alert-77", "rep-77");
    }

    @Test
    void otherSourcesAreNotSourceProjections() {
        var report = RetrievedPersonalContext.available("MEDICAL_REPORT", "rep-1", "Report",
                new MedicalReportContext("rep-1", "Report", "LAB", "COMPLETED", null, List.of()));
        assertThat(prepare("Explain my ALT", report)).isEmpty();
        assertThat(prepare("Show my meal", RetrievedPersonalContext.unsupported("MEAL_ANALYSIS", null, "Meal", "x"))).isEmpty();
    }

    @Test
    void attachedReportSummaryUsesTheOwnershipVerifiedReportSeam() {
        var biomarkers = List.of(
                new MedicalReportBiomarkerContext("ALT", "ALT", "LIVER", 62.0, "EQ", "U/L", 7.0, 56.0, "RANGE", "HIGH"),
                new MedicalReportBiomarkerContext("SODIUM", "Sodium", "ELECTROLYTES", 139.0, "EQ", "mmol/L", 135.0, 145.0, "RANGE", "NORMAL"));
        when(personal.retrieveMedicalReport(OWNER, "rep-1")).thenReturn(RetrievedPersonalContext.available("MEDICAL_REPORT",
                "rep-1", "Report", new MedicalReportContext("rep-1", "Report", "LAB", "COMPLETED", LocalDate.of(2026, 11, 1), biomarkers)));
        var prepared = preparation.prepareAttachedReportSummary(
                new RetrievalRequest(OWNER, "explain these insights", "MEDICAL_REPORT", "rep-1"), List.of());
        assertThat(prepared.context().purpose()).isEqualTo(ResponseContext.Purpose.FULL_REPORT_SUMMARY);
        assertThat(prepared.context().measurements()).extracting(ResponseContext.Measurement::canonicalCode)
                .containsExactly("ALT", "SODIUM");

        when(personal.retrieveMedicalReport(OWNER, "someone-elses-report")).thenThrow(new ResourceNotFoundException("Medical report not found."));
        assertThatThrownBy(() -> preparation.prepareAttachedReportSummary(
                new RetrievalRequest(OWNER, "explain these insights", "MEDICAL_REPORT", "someone-elses-report"), List.of()))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> preparation.prepareAttachedReportSummary(
                new RetrievalRequest(OWNER, "explain these insights", "HEALTH_SUMMARY", null), List.of()))
                .isInstanceOf(AiProviderException.class);
    }

    private java.util.Optional<SourceProjection> prepare(String question, RetrievedPersonalContext context) {
        return preparation.prepareSource(new RetrievalRequest(OWNER, question, null, null), List.of(),
                new RetrievalResult(RetrievalMode.PERSONAL_ONLY, List.of(context), List.of()));
    }

    private RetrievedPersonalContext band(List<SensorReadingContext> readings) {
        return RetrievedPersonalContext.available("SENSOR_READING", "latestSensorReadings", "Latest sensor readings",
                new SensorReadingsContext(readings));
    }
}
