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
    private static final java.time.Clock TODAY_2026_11_26 = java.time.Clock.fixed(
            Instant.parse("2026-11-26T08:00:00Z"), ZoneOffset.UTC);
    private final MealNotesService service = new MealNotesService(reports, TODAY_2026_11_26);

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
        BiomarkerDocument noValue = new BiomarkerDocument("HDL_C", "HDL", null, null, null, "mg/dL", null, null,
                null, ReferenceSource.REPORT, null, "LOW", 1);
        when(reports.findByUidOrderByUploadedAtDesc("uid")).thenReturn(List.of(
                report("foreign", "COMPLETED", "someone-else", LocalDate.parse("2026-05-01"), marker("HDL", "LOW")),
                report("failed", "FAILED", "uid", LocalDate.parse("2026-05-01"), marker("HDL", "LOW")),
                report("no-value", "COMPLETED", "uid", LocalDate.parse("2026-05-01"), noValue)));

        assertThat(service.notesFor("uid", List.of(FoodCategory.FRIED_FOOD))).isEmpty();
    }

    @Test
    void reportAliasesAndStandardRangesAreRecognized() {
        when(reports.findByUidOrderByUploadedAtDesc("uid")).thenReturn(List.of(report("rep", "COMPLETED", "uid",
                LocalDate.parse("2026-05-01"), new BiomarkerDocument("HDL", "HDL", null, 30.0, null, "mg/dL",
                        null, null, null, ReferenceSource.NONE, null, "LOW", 1))));

        assertThat(service.notesFor("uid", List.of(FoodCategory.FISH_SEAFOOD))).singleElement().satisfies(note -> {
            assertThat(note.key()).isEqualTo("FISH_NUTS_UNSATURATED_FAT");
            assertThat(note.biomarker()).isEqualTo("HDL_C");
            assertThat(note.standardRange()).isTrue();
        });
    }

    @Test
    void reportsOutsideTheTwentyFourMonthEvidenceWindowAreNotUsed() {
        // Window start for 2026-11-26 (Asia/Riyadh) is 2024-11-26, inclusive.
        when(reports.findByUidOrderByUploadedAtDesc("uid")).thenReturn(List.of(
                report("too-old", "COMPLETED", "uid", LocalDate.parse("2024-11-25"), marker("HBA1C", "HIGH"))));
        assertThat(service.notesFor("uid", List.of(FoodCategory.SUGARY_DRINK))).isEmpty();

        when(reports.findByUidOrderByUploadedAtDesc("uid")).thenReturn(List.of(
                report("first-day", "COMPLETED", "uid", LocalDate.parse("2024-11-26"), marker("HBA1C", "HIGH"))));
        assertThat(service.notesFor("uid", List.of(FoodCategory.SUGARY_DRINK)))
                .extracting(StoredMealNote::reportId).containsExactly("first-day");
    }

    @Test
    void anOutOfWindowFlagNeverStandsInForAMissingNewerValue() {
        // The newest in-window report has no HbA1c; the only HbA1c is outside the window: no note.
        when(reports.findByUidOrderByUploadedAtDesc("uid")).thenReturn(List.of(
                report("recent", "COMPLETED", "uid", LocalDate.parse("2026-10-01"), marker("LDL_C", "NORMAL")),
                report("old", "COMPLETED", "uid", LocalDate.parse("2023-01-01"), marker("HBA1C", "HIGH"))));

        assertThat(service.notesFor("uid", List.of(FoodCategory.DATES))).isEmpty();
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
