package com.repocare.backend.trend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.repocare.backend.common.response.ApiResponse;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import com.repocare.backend.trend.dto.GetTrendsResponse;
import com.repocare.backend.trend.dto.TrendPointResponse;
import com.repocare.backend.trend.dto.TrendResponse;
import com.repocare.backend.trend.dto.TrendSummaryResponse;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

class TrendControllerTests {

    private static final AuthenticatedFirebasePrincipal PRINCIPAL =
            new AuthenticatedFirebasePrincipal("uid-123", "user@example.com", "User", true);

    private final TrendService trendService = mock(TrendService.class);
    private final TrendController controller = new TrendController(trendService);

    @Test
    void noFiltersDelegateAuthenticatedPrincipalAndReturnEmptyMessage() {
        GetTrendsResponse empty = new GetTrendsResponse(List.of(), List.of(), null, Instant.EPOCH);
        when(trendService.getTrends(PRINCIPAL, null, null, null, null)).thenReturn(empty);

        ResponseEntity<ApiResponse<GetTrendsResponse>> response =
                controller.getTrends(PRINCIPAL, null, null, null, null);

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().message()).isEqualTo("No trend data is available yet.");
        verify(trendService).getTrends(PRINCIPAL, null, null, null, null);
    }

    @Test
    void eachCategoryIsDelegatedWithoutChangingTheStableResponseShape() {
        GetTrendsResponse empty = new GetTrendsResponse(List.of(), List.of(), null, Instant.EPOCH);
        for (String category : List.of("BIOMARKER", "SENSOR", "HEALTH_SCORE")) {
            when(trendService.getTrends(PRINCIPAL, category, null, null, null)).thenReturn(empty);

            ResponseEntity<ApiResponse<GetTrendsResponse>> response =
                    controller.getTrends(PRINCIPAL, category, null, null, null);

            assertThat(response.getBody().data().biomarkerTrends()).isEmpty();
            assertThat(response.getBody().data().sensorTrends()).isEmpty();
            assertThat(response.getBody().data().healthScoreTrend()).isNull();
            verify(trendService).getTrends(PRINCIPAL, category, null, null, null);
        }
    }

    @Test
    void datesAndLimitAreDelegatedAndPopulatedResultUsesSuccessMessage() {
        LocalDate from = LocalDate.of(2026, 1, 1);
        LocalDate to = LocalDate.of(2026, 6, 30);
        GetTrendsResponse populated = new GetTrendsResponse(List.of(trend()), List.of(), null, Instant.EPOCH);
        when(trendService.getTrends(PRINCIPAL, "BIOMARKER", from, to, 10)).thenReturn(populated);

        ResponseEntity<ApiResponse<GetTrendsResponse>> response =
                controller.getTrends(PRINCIPAL, "BIOMARKER", from, to, 10);

        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().message()).isEqualTo("Trends retrieved successfully.");
        verify(trendService).getTrends(PRINCIPAL, "BIOMARKER", from, to, 10);
    }

    private TrendResponse trend() {
        return new TrendResponse(
                "biomarker:LDL",
                "BIOMARKER",
                "LDL Cholesterol",
                "LDL",
                "mg/dL",
                "UNKNOWN",
                List.of(
                        new TrendPointResponse(100.0, "mg/dL", LocalDate.of(2026, 1, 1),
                                "MEDICAL_REPORT", "report-1", "NORMAL", null),
                        new TrendPointResponse(110.0, "mg/dL", LocalDate.of(2026, 2, 1),
                                "MEDICAL_REPORT", "report-2", "HIGH", null)
                ),
                new TrendSummaryResponse("LDL Cholesterol history", "History is available.")
        );
    }
}
