package com.repocare.backend.ai.chat;

import static org.assertj.core.api.Assertions.assertThat;

import com.repocare.backend.ai.response.ResponseContext;
import com.repocare.backend.ai.response.SourceProjection;
import com.repocare.backend.ai.response.SourceProjection.BandReading;
import com.repocare.backend.ai.response.SourceProjection.TypicalRange;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class SourceExplanationNumbersTests {
    private static final Instant NOW = Instant.parse("2026-11-24T09:00:00Z");
    private final PersonalSourceFormatter formatter = new PersonalSourceFormatter(Clock.fixed(NOW, ZoneOffset.UTC));
    private final SourceProjection band = new SourceProjection(SourceProjection.Kind.BAND_READINGS,
            new ResponseContext.Language(ResponseContext.AnswerLanguage.EN, false), "q",
            List.of(new BandReading("heartRate", 75.0, NOW.minusSeconds(300)), new BandReading("spo2", 97.0, NOW),
                    new BandReading("bodyTemperature", 33.5, NOW)), List.of(), List.of(), Map.of());

    @ParameterizedTest
    @CsvSource({"heartRate,59.9,BELOW", "heartRate,60,WITHIN", "heartRate,100,WITHIN", "heartRate,128,ABOVE",
            "spo2,94,BELOW", "spo2,95,WITHIN", "spo2,100,WITHIN", "bodyTemperature,39,NOT_CLASSIFIED",
            "bodyTemperature,30,NOT_CLASSIFIED"})
    void backendComputesTheTypicalRangeFlag(String type, double value, TypicalRange expected) {
        assertThat(new BandReading(type, value, NOW).typicalRange()).isEqualTo(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Your heart rate of 75 bpm is within the usual adult resting range of 60–100 bpm.",
            "Your blood oxygen of 97% is within 95–100%; your wrist temperature was 33.5 °C.",
            "Recorded 5 minutes ago, your SpO2 and HbA1c-style labels contain no numbers.",
            "معدل نبضك ٧٥ ضمن المعدل المعتاد ٦٠–١٠٠.", "No numbers here."})
    void suppliedValuesBoundsAndRelativeTimesAreAllowed(String text) {
        assertThat(SourceExplanationNumbers.onlyAllowed(text, SourceExplanationNumbers.allowed(band, formatter))).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"Your heart rate of 76 bpm is normal.", "A normal temperature is 37 °C.",
            "Aim for 150 minutes of exercise.", "Your average was 74.5 bpm.", "معدل نبضك ٨٠."})
    void anyOtherNumberIsRejected(String text) {
        assertThat(SourceExplanationNumbers.onlyAllowed(text, SourceExplanationNumbers.allowed(band, formatter))).isFalse();
    }

    @Test
    void healthSummaryAllowsScorePointsCountsAndFixedScaleNumbersOnly() {
        var summary = new SourceProjection(SourceProjection.Kind.HEALTH_SUMMARY,
                new ResponseContext.Language(ResponseContext.AnswerLanguage.EN, false), "q", List.of(), List.of(), List.of(),
                Map.of(), new SourceProjection.HealthSummaryItem(72, "GOOD",
                        List.of(new SourceProjection.ScoreBasisRow("BMI", "USED", 70, null)),
                        List.of(new SourceProjection.AttentionRow("MEDICAL_REPORT", "CBC", 2, null)), NOW), List.of(), null);
        var allowed = SourceExplanationNumbers.allowed(summary, formatter);
        assertThat(SourceExplanationNumbers.onlyAllowed("Your score is 72 out of 100; BMI gave 70 points; 2 results; 3 factors; age 20.", allowed)).isTrue();
        assertThat(SourceExplanationNumbers.onlyAllowed("Your score is 73.", allowed)).isFalse();
        assertThat(SourceExplanationNumbers.checked(SourceProjection.Kind.HEALTH_ALERTS)).isFalse();
    }
}
