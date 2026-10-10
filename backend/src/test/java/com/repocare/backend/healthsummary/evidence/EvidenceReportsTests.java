package com.repocare.backend.healthsummary.evidence;

import static com.repocare.backend.healthsummary.evidence.EvidenceFixtures.TODAY;
import static com.repocare.backend.healthsummary.evidence.EvidenceFixtures.completed;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class EvidenceReportsTests {

    @Test
    void reportExactlyTwentyFourMonthsOldIsInWindowAndOneDayOlderIsOut() {
        EvidenceReport edge = completed("edge", "2024-10-11");
        EvidenceReport older = completed("older", "2024-10-10");

        assertThat(EvidenceReports.inWindow(edge, TODAY)).isTrue();
        assertThat(EvidenceReports.inWindow(older, TODAY)).isFalse();
        assertThat(EvidenceReports.windowed(List.of(edge, older), TODAY))
                .extracting(EvidenceReport::reportId).containsExactly("edge");
    }

    @Test
    void missingReportDateUsesRiyadhDateOfUploadedAt() {
        EvidenceReport report = new EvidenceReport("rep-1", "COMPLETED", null,
                Instant.parse("2026-10-09T22:00:00Z"), null, List.of());

        // 22:00Z on 2026-10-09 is 01:00 on 2026-10-10 in Asia/Riyadh.
        assertThat(EvidenceReports.effectiveDate(report)).isEqualTo(LocalDate.parse("2026-10-10"));
    }

    @Test
    void reportDateTakesPrecedenceOverUploadedAt() {
        EvidenceReport report = new EvidenceReport("rep-1", "COMPLETED", LocalDate.parse("2026-09-01"),
                Instant.parse("2026-10-09T22:00:00Z"), null, List.of());

        assertThat(EvidenceReports.effectiveDate(report)).isEqualTo(LocalDate.parse("2026-09-01"));
    }

    @Test
    void orderingBreaksTiesByEffectiveDateThenProcessedAtThenUploadedAtThenReportId() {
        LocalDate date = LocalDate.parse("2026-09-01");
        Instant early = Instant.parse("2026-09-01T08:00:00Z");
        Instant late = Instant.parse("2026-09-01T09:00:00Z");
        EvidenceReport newestDate = report("a-newest-date", LocalDate.parse("2026-09-02"), early, early);
        EvidenceReport laterProcessed = report("b-later-processed", date, early, late);
        EvidenceReport laterUploaded = report("c-later-uploaded", date, late, early);
        EvidenceReport tieB = report("e-tie", date, early, early);
        EvidenceReport tieA = report("d-tie", date, early, early);

        assertThat(EvidenceReports.windowed(List.of(tieB, laterUploaded, tieA, laterProcessed, newestDate), TODAY))
                .extracting(EvidenceReport::reportId)
                .containsExactly("a-newest-date", "b-later-processed", "c-later-uploaded", "d-tie", "e-tie");
    }

    @Test
    void nonCompletedReportsAreIgnored() {
        List<EvidenceReport> reports = List.of(
                status("processing", "PROCESSING"),
                status("failed", "FAILED"),
                status("unsupported", "UNSUPPORTED"),
                status("uploading", "UPLOADING"),
                status("completed", "COMPLETED"));

        assertThat(EvidenceReports.windowed(reports, TODAY)).extracting(EvidenceReport::reportId)
                .containsExactly("completed");
    }

    @Test
    void reportWithoutAnyDateIsNotEvidence() {
        EvidenceReport undated = new EvidenceReport("undated", "COMPLETED", null, null, null, List.of());

        assertThat(EvidenceReports.windowed(List.of(undated), TODAY)).isEmpty();
    }

    private EvidenceReport report(String reportId, LocalDate reportDate, Instant uploadedAt, Instant processedAt) {
        return new EvidenceReport(reportId, "COMPLETED", reportDate, uploadedAt, processedAt, List.of());
    }

    private EvidenceReport status(String reportId, String status) {
        return new EvidenceReport(reportId, status, LocalDate.parse("2026-09-01"),
                Instant.parse("2026-09-01T08:00:00Z"), null, List.of());
    }
}
