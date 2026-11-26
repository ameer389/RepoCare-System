package com.repocare.backend.ai.context;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.repocare.backend.alert.HealthAlertService;
import com.repocare.backend.common.exception.ResourceNotFoundException;
import com.repocare.backend.device.DeviceService;
import com.repocare.backend.firebase.repository.MedicalReportReadRepository;
import com.repocare.backend.healthsummary.HealthSummaryService;
import com.repocare.backend.profile.ProfileService;
import com.repocare.backend.report.MedicalReportService;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import com.repocare.backend.sensor.SensorReadingService;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

/** MEAL_ANALYSIS personal context: recent meals or one owned meal, UID-scoped; no sensor or report reads. */
class MealContextRetrievalTests {

    private final AuthenticatedFirebasePrincipal owner = new AuthenticatedFirebasePrincipal("uid-owner", null, null, true);
    private final RecentMealReader reader = mock(RecentMealReader.class);
    private final SensorReadingService sensors = mock(SensorReadingService.class);
    private final MedicalReportReadRepository reports = mock(MedicalReportReadRepository.class);
    private final MealContext meal = new MealContext("meal-1", LocalDate.parse("2026-11-25"), "Lunch",
            List.of("FRIED_FOOD"), List.of());

    @Test
    void recentMealsComeFromTheMealReaderForTheCaller() {
        when(reader.recentMeals("uid-owner")).thenReturn(List.of(meal));

        RetrievedPersonalContext context = service(reader).retrieveMealAnalysis(owner, null);

        assertThat(context.status()).isEqualTo(PersonalContextStatus.AVAILABLE);
        assertThat(context.contextType()).isEqualTo("MEAL_ANALYSIS");
        assertThat(context.payload()).isEqualTo(new MealHistoryContext(List.of(meal), false));
        verifyNoInteractions(sensors, reports);
    }

    @Test
    void anAttachedMealIsThatOwnedMealOrNotFound() {
        when(reader.meal("uid-owner", "meal-1")).thenReturn(Optional.of(meal));
        when(reader.meal("uid-owner", "foreign")).thenReturn(Optional.empty());

        assertThat(service(reader).retrieveMealAnalysis(owner, "meal-1").payload())
                .isEqualTo(new MealHistoryContext(List.of(meal), true));
        assertThatThrownBy(() -> service(reader).retrieveMealAnalysis(owner, "foreign"))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void withoutMealAnalysisTheContextStaysUnsupported() {
        assertThat(service(null).retrieveMealAnalysis(owner, null).status()).isEqualTo(PersonalContextStatus.UNSUPPORTED);
    }

    @SuppressWarnings("unchecked")
    private PersonalContextRetrievalService service(RecentMealReader mealReader) {
        ObjectProvider<RecentMealReader> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(mealReader);
        return new PersonalContextRetrievalService(mock(HealthSummaryService.class), mock(MedicalReportService.class),
                mock(HealthAlertService.class), sensors, mock(DeviceService.class), mock(ProfileService.class), reports,
                null, provider);
    }
}
