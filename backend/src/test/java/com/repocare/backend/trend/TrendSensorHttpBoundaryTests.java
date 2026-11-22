package com.repocare.backend.trend;

import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.google.cloud.firestore.Firestore;
import com.repocare.backend.ai.AiProvider;
import com.repocare.backend.ai.retrieval.RetrievalManager;
import com.repocare.backend.common.time.RepoCareTime;
import com.repocare.backend.firebase.document.SensorReadingDocument;
import com.repocare.backend.firebase.repository.MedicalReportReadRepository;
import com.repocare.backend.firebase.repository.SensorReadingReadRepository;
import com.repocare.backend.report.ReportFileStorage;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import com.repocare.backend.security.FirebaseTokenVerifier;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** Runs the real controller, TrendService, SensorReadingService, and aggregator over mocked repositories. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class TrendSensorHttpBoundaryTests {

    private static final AuthenticatedFirebasePrincipal PRINCIPAL =
            new AuthenticatedFirebasePrincipal("uid-123", "user@example.com", "User", true);

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean(name = "aiChatProvider")
    private AiProvider aiProvider;

    @MockitoBean
    private RetrievalManager retrievalManager;

    @MockitoBean
    private FirebaseTokenVerifier tokenVerifier;

    @MockitoBean
    private Firestore firestore;

    @MockitoBean
    private ReportFileStorage reportFileStorage;

    @MockitoBean
    private MedicalReportReadRepository medicalReportReadRepository;

    @MockitoBean
    private SensorReadingReadRepository sensorReadingReadRepository;

    @BeforeEach
    void authenticate() {
        when(tokenVerifier.verify("valid-token")).thenReturn(PRINCIPAL);
    }

    @Test
    void sensorCategoryReturnsDailyAverageTrendShape() throws Exception {
        // Three Riyadh days inside the default 30-day window. Day 1 also has a SUSPECT reading, which must not count.
        LocalDate today = RepoCareTime.today(Clock.systemUTC());
        LocalDate day1 = today.minusDays(3);
        LocalDate day2 = today.minusDays(2);
        LocalDate day3 = today.minusDays(1);
        when(sensorReadingReadRepository.findByUid(eq("uid-123"), isNull(), eq("heartRate"), any(), any(), eq(2000)))
                .thenReturn(List.of(
                        heartRate(80.0, "VALID", day3),
                        heartRate(72.0, "VALID", day2),
                        heartRate(71.0, "VALID", day1),
                        heartRate(73.0, "VALID", day1),
                        heartRate(190.0, "SUSPECT", day1)));

        mockMvc.perform(get("/api/v1/trends")
                        .param("category", "SENSOR")
                        .header("Authorization", "Bearer valid-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Trends retrieved successfully."))
                .andExpect(jsonPath("$.data.biomarkerTrends").isEmpty())
                .andExpect(jsonPath("$.data.healthScoreTrend", nullValue()))
                .andExpect(jsonPath("$.data.sensorTrends.length()").value(1))
                .andExpect(jsonPath("$.data.sensorTrends[0].trendId").value("sensor:heartRate"))
                .andExpect(jsonPath("$.data.sensorTrends[0].category").value("SENSOR"))
                .andExpect(jsonPath("$.data.sensorTrends[0].name").value("Heart Rate"))
                .andExpect(jsonPath("$.data.sensorTrends[0].code").value("heartRate"))
                .andExpect(jsonPath("$.data.sensorTrends[0].unit").value("bpm"))
                .andExpect(jsonPath("$.data.sensorTrends[0].direction").value("INCREASING"))
                .andExpect(jsonPath("$.data.sensorTrends[0].points.length()").value(3))
                .andExpect(jsonPath("$.data.sensorTrends[0].points[0].value").value(72.0))
                .andExpect(jsonPath("$.data.sensorTrends[0].points[0].unit").value("bpm"))
                .andExpect(jsonPath("$.data.sensorTrends[0].points[0].recordedDate").value(day1.toString()))
                .andExpect(jsonPath("$.data.sensorTrends[0].points[0].sourceType").value("SENSOR_READING"))
                .andExpect(jsonPath("$.data.sensorTrends[0].points[0].sourceId", nullValue()))
                .andExpect(jsonPath("$.data.sensorTrends[0].points[0].flag", nullValue()))
                .andExpect(jsonPath("$.data.sensorTrends[0].points[0].quality").value("VALID"))
                .andExpect(jsonPath("$.data.sensorTrends[0].points[2].recordedDate").value(day3.toString()))
                .andExpect(jsonPath("$.data.sensorTrends[0].summary.title").value("Heart Rate trend"))
                .andExpect(jsonPath("$.data.sensorTrends[0].summary.message").value(
                        "Daily average from your device readings over 3 days. "
                                + "The daily averages went up over this period."));

        verifyNoInteractions(medicalReportReadRepository);
    }

    @Test
    void sensorCategoryWithNoReadingsReturnsEmptyStateWithoutFakeTrends() throws Exception {
        mockMvc.perform(get("/api/v1/trends")
                        .param("category", "SENSOR")
                        .header("Authorization", "Bearer valid-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("No trend data is available yet."))
                .andExpect(jsonPath("$.data.biomarkerTrends").isEmpty())
                .andExpect(jsonPath("$.data.sensorTrends").isEmpty())
                .andExpect(jsonPath("$.data.healthScoreTrend", nullValue()));
    }

    private static SensorReadingDocument heartRate(double value, String quality, LocalDate riyadhDay) {
        Instant at = riyadhDay.atTime(LocalTime.NOON).atZone(RepoCareTime.BUSINESS_ZONE).toInstant();
        return new SensorReadingDocument("r", "uid-123", "r", "dev-1", "RepoCare Band", "heartRate", value, "bpm",
                quality, "FLUTTER_BLE", at, at, null);
    }
}
