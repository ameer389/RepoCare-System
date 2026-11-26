package com.repocare.backend.meal.notes;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.repocare.backend.ai.meal.FoodCategory;
import com.repocare.backend.firebase.document.BiomarkerDocument;
import com.repocare.backend.firebase.document.MedicalReportDocument;
import com.repocare.backend.firebase.document.ReferenceSource;
import com.repocare.backend.firebase.repository.MedicalReportReadRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The newest COMPLETED value per biomarker decides; band readings are never involved (no sensor dependency). */
class MealNotesServiceTests {

    private final MedicalReportReadRepository reports = mock(MedicalReportReadRepository.class);
    private final MealNotesService service = new MealNotesService(reports);

    @Test
    void newerNormalValueWinsOverAnOlderFlaggedOne() {
        when(reports.findByUidOrderByUploadedAtDesc("uid")).thenReturn(List.of(
                report("old", "COMPLETED", "uid", LocalDate.parse("2025-01-01"), marker("HBA1C", "HIGH")),
                report("new", "COMPLETED", "uid", LocalDate.parse("2026-01-01"), marker("HBA1C", "NORMAL"))));

        assertThat(service.notesFor("uid", List.of(FoodCategory.SUGARY_DRINK))).isEmpty();
    }

    @Test
    void evidenceOrderUsesTheReportDateNotTheUploadOrder() {
        // Uploaded later, but its report date is older: the other report is the newest.
        MedicalReportDocument olderDateUploadedLast = report("late-upload", "COMPLETED", "uid",
                LocalDate.parse("2024-03-01"), marker("LDL_C", "NORMAL"));
        MedicalReportDocument newerDate = report("newer", "COMPLETED", "uid", LocalDate.parse("2026-03-01"),
                marker("LDL", "HIGH"));
        when(reports.findByUidOrderByUploadedAtDesc("uid")).thenReturn(List.of(olderDateUploadedLast, newerDate));

        assertThat(service.notesFor("uid", List.of(FoodCategory.RED_MEAT))).singleElement().satisfies(note -> {
            assertThat(note.key()).isEqualTo("MEAT_SATURATED_FAT");
            assertThat(note.biomarker()).isEqualTo("LDL_C");
            assertThat(note.reportId()).isEqualTo("newer");
            assertThat(note.reportDate()).isEqualTo(LocalDate.parse("2026-03-01"));
        });
    }

    @Test
    void onlyOwnedCompletedReportsAndValuedBiomarkersCount() {
        BiomarkerDocument noValue = new BiomarkerDocument("HGB", "Hemoglobin", null, null, null, "g/dL", null, null,
                null, ReferenceSource.REPORT, null, "LOW", 1);
        when(reports.findByUidOrderByUploadedAtDesc("uid")).thenReturn(List.of(
                report("foreign", "COMPLETED", "someone-else", LocalDate.parse("2026-05-01"), marker("HEMOGLOBIN", "LOW")),
                report("failed", "FAILED", "uid", LocalDate.parse("2026-05-01"), marker("HEMOGLOBIN", "LOW")),
                report("no-value", "COMPLETED", "uid", LocalDate.parse("2026-05-01"), noValue)));

        assertThat(service.notesFor("uid", List.of(FoodCategory.POULTRY))).isEmpty();
    }

    @Test
    void reportAliasesAndStandardRangesAreRecognized() {
        when(reports.findByUidOrderByUploadedAtDesc("uid")).thenReturn(List.of(report("rep", "COMPLETED", "uid",
                LocalDate.parse("2026-05-01"), new BiomarkerDocument("HEMOGLOBIN", "Hb", null, 10.0, null, "g/dL",
                        null, null, null, ReferenceSource.TRUSTED_FALLBACK, null, "LOW", 1))));

        assertThat(service.notesFor("uid", List.of(FoodCategory.POULTRY))).singleElement().satisfies(note -> {
            assertThat(note.key()).isEqualTo("IRON_FOODS_HEMOGLOBIN");
            assertThat(note.biomarker()).isEqualTo("HGB");
            assertThat(note.standardRange()).isTrue();
        });
    }

    @Test
    void onlyTheTwentyNewestCompletedReportsAreSearched() {
        List<MedicalReportDocument> list = new ArrayList<>();
        for (int day = 1; day <= 20; day++) {
            list.add(report("rep-" + day, "COMPLETED", "uid", LocalDate.parse("2026-01-01").plusDays(day),
                    marker("GLUCOSE_RANDOM", "HIGH")));
        }
        list.add(report("oldest", "COMPLETED", "uid", LocalDate.parse("2025-01-01"), marker("HBA1C", "HIGH")));
        when(reports.findByUidOrderByUploadedAtDesc("uid")).thenReturn(list);

        assertThat(service.notesFor("uid", List.of(FoodCategory.SUGARY_DRINK))).isEmpty();
    }

    @Test
    void mealsWithoutATableCategoryNeverReadReports() {
        assertThat(service.notesFor("uid", List.of(FoodCategory.OTHER, FoodCategory.UNSWEETENED_DRINK))).isEmpty();
        assertThat(service.notesFor("uid", List.of())).isEmpty();
        verifyNoInteractions(reports);
    }

    private static BiomarkerDocument marker(String code, String flag) {
        return new BiomarkerDocument(code, code, null, 5.0, null, "unit", null, null, null, ReferenceSource.REPORT,
                null, flag, 1);
    }

    private static MedicalReportDocument report(String id, String status, String uid, LocalDate date,
            BiomarkerDocument... biomarkers) {
        // Upload order is the reverse of the list order the test gives, so the evidence order must be computed.
        Instant uploaded = Instant.now().minusSeconds(Math.abs(id.hashCode() % 1000));
        return new MedicalReportDocument(id, uid, id, "Report", null, List.of(), status, date, uploaded,
                date.atStartOfDay(ZoneOffset.UTC).toInstant(), null, null, null, null, null, null, null, null, null,
                List.of(biomarkers), uploaded, uploaded);
    }
}
