package com.repocare.backend.report.testkit;

import static org.assertj.core.api.Assertions.assertThat;

import com.repocare.backend.firebase.document.BiomarkerDocument;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/**
 * Command-line tool that writes the synthetic Health Summary kit PDFs to a local, git-ignored folder.
 *
 * <p>The class name does not match the Surefire default includes ({@code *Test}, {@code *Tests}),
 * so the normal suite never runs it. Run from {@code backend/}:
 *
 * <pre>
 * .\mvnw.cmd test -Dtest=HealthSummaryPdfKitTool
 * .\mvnw.cmd test -Dtest=HealthSummaryPdfKitTool -Dkit.out=C:\some\folder
 * </pre>
 */
class HealthSummaryPdfKitTool {

    private static final String DEFAULT_OUTPUT = "../local-test-data/health-summary/pdfs";

    @Test
    void generateKitPdfs() throws IOException {
        Path output = Path.of(System.getProperty("kit.out", DEFAULT_OUTPUT)).toAbsolutePath().normalize();
        Files.createDirectories(output);
        SyntheticLabReportPdfRenderer renderer = new SyntheticLabReportPdfRenderer();
        SyntheticLabReportParsing parsing = new SyntheticLabReportParsing();

        StringBuilder report = new StringBuilder("Health Summary kit output: ").append(output).append('\n');
        for (SyntheticLabReportSpec spec : SyntheticLabReportSpec.loadAll()) {
            Path file = output.resolve(spec.id() + ".pdf");
            Files.write(file, renderer.render(spec));

            SyntheticLabReportParsing.Result result =
                    parsing.parse(Files.readAllBytes(file), HealthSummaryPdfKitTests.KIT_DEMOGRAPHICS);
            report.append("\n").append(file.getFileName())
                    .append("  upload reportType=").append(spec.uploadReportType())
                    .append("  source=").append(result.source())
                    .append("  nativeTextUsable=").append(result.nativeTextUsable())
                    .append("  detected=").append(result.detectedPanels()).append('\n');
            for (BiomarkerDocument biomarker : result.measuredBiomarkers()) {
                report.append(String.format("  %-18s %-6s %8s %-10s ref=%-12s %-8s flag=%s%n",
                        biomarker.code(), biomarker.valueComparator(), biomarker.value(), biomarker.unit(),
                        biomarker.referenceRangeRaw(), biomarker.referenceSource(), biomarker.flag()));
            }
            assertThat(result.measuredBiomarkers()).as(spec.id()).hasSameSizeAs(spec.expected());
        }
        System.out.println(report);
    }
}
