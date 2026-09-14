package com.repocare.backend.report.parsing;

import static org.assertj.core.api.Assertions.assertThat;

import com.repocare.backend.firebase.document.DetectedReportType;
import com.repocare.backend.report.extraction.BoundingBox;
import com.repocare.backend.report.extraction.ExtractedDocument;
import com.repocare.backend.report.extraction.ExtractedPage;
import com.repocare.backend.report.extraction.ExtractionSource;
import com.repocare.backend.report.extraction.PageLayout;
import com.repocare.backend.report.extraction.PositionedText;
import com.repocare.backend.report.extraction.TextGranularity;
import com.repocare.backend.report.rules.BiomarkerCatalog;
import com.repocare.backend.report.rules.DemographicContext;
import com.repocare.backend.report.structured.StructuredReportPipeline;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class SaudiRealWorldHoldoutRegressionTests {
    private final MedicalReportTextNormalizer normalizer = new MedicalReportTextNormalizer();
    private final ReportRowExtractor extractor = new ReportRowExtractor(new BiomarkerCatalog());

    @Test
    void nativeFragmentDifferentialKeepsActualPercentAndAbsoluteColumnOwnership() {
        NormalizedDocument document = normalize("CBC PARAMETERS", cbcDifferentialGeometry());
        assertThat(document.logicalLabRows()).anyMatch(row -> !row.measurementGroups().isEmpty());
        List<ParsedRow> rows = extractor.extract(document, DetectedReportType.CBC);

        assertValues(rows, Map.ofEntries(
                Map.entry("BASO_PCT", "1.0"), Map.entry("BASO_ABS", "0.10"),
                Map.entry("EOS_PCT", "7.1"), Map.entry("EOS_ABS", "0.60"),
                Map.entry("NEUT_PCT", "51.7"), Map.entry("NEUT_ABS", "4.70"),
                Map.entry("LYMPH_PCT", "35.4"), Map.entry("LYMPH_ABS", "3.20"),
                Map.entry("MONO_PCT", "4.8"), Map.entry("MONO_ABS", "0.40")));
        assertThat(rows).filteredOn(row -> row.definition().code().endsWith("_PCT"))
                .allSatisfy(row -> assertThat(row.candidate().rawUnitText()).isEqualTo("%"));
        assertThat(rows).filteredOn(row -> row.definition().code().endsWith("_ABS"))
                .allSatisfy(row -> assertThat(row.candidate().rawUnitText()).isEqualTo("x10^3/ul"));
    }

    @Test
    void staggeredNativeLipidUnitsSupplyTheExistingTwoCoreDetectorRule() {
        NormalizedDocument document = normalize("""
                Fasting blood sugar
                Serum Total Cholesterol
                Serum Triglycerides (TG)
                Urea in Serum
                Blood Urea Nitrogen (BUN)
                Creatinine in Serum
                """, lipidGeometry());
        assertThat(document.logicalLabRows()).anyMatch(row -> row.labelRegionText().contains("Cholesterol"));

        List<ParsedRow> rows = extractor.extract(document, DetectedReportType.LIPID_PROFILE);
        assertValues(rows, Map.of("TOTAL_CHOLESTEROL", "221", "TRIGLYCERIDES", "103.00"));
        assertThat(rows).allSatisfy(row -> assertThat(row.candidate().rawUnitText())
                .isEqualToIgnoringCase("mg/dl"));
        assertThat(new PanelDetector().detect(document).detectedPanelTypes())
                .contains(DetectedReportType.LIPID_PROFILE);
    }

    @Test
    void splitNativeEgfrRowUsesExplicitValueAndIndexedUnitWithoutConsumingProse() {
        NormalizedDocument document = normalize("""
                Chloride in Plasma
                Calcium (Total)
                Iron (Fe)
                BUN/Creatinine Ratio
                Estimated Glomerular Filtration Rate
                Vitamin B12
                Vitamin D
                """, egfrGeometry());

        List<ParsedRow> rows = extractor.extract(document, DetectedReportType.KFT);
        assertThat(rows).filteredOn(row -> row.definition().code().equals("EGFR"))
                .singleElement().satisfies(row -> {
                    assertThat(row.candidate().rawValueText()).isEqualTo("91.2");
                    assertThat(row.candidate().rawReferenceRangeText()).isBlank();
                });
        assertThat(rows).noneMatch(row -> row.candidate().rawLabel().matches("(?i).*iron.*|.*vitamin.*"));

        List<ParsedRow> ratio = extract("BUN/Creatinine Ratio 15.9 mg/dl 8 - 21",
                DetectedReportType.KFT);
        var structured = new StructuredReportPipeline().structure(
                ratio.stream().map(ParsedRow::candidate).toList(), Set.of(DetectedReportType.KFT),
                new DemographicContext(null, null));
        assertThat(structured.biomarkers()).filteredOn(value -> value.code().equals("BUN_CREATININE_RATIO"))
                .singleElement().satisfies(value -> assertThat(value.value()).isNull());

        var egfrStructured = new StructuredReportPipeline().structure(
                rows.stream().map(ParsedRow::candidate).toList(), Set.of(DetectedReportType.KFT),
                new DemographicContext(null, null));
        assertThat(egfrStructured.biomarkers()).filteredOn(value -> value.code().equals("EGFR"))
                .singleElement().satisfies(value -> {
                    assertThat(value.value()).isEqualByComparingTo("91.2");
                    assertThat(value.unit()).isEqualTo("mL/min/1.73m²");
                });
    }

    @Test
    void priorSafetyNegativesRemainRejectedAlongsideNativeLayoutRecovery() {
        assertThat(extract("guideline discussion HbA1c 4.50 % < 5.70",
                DetectedReportType.BLOOD_GLUCOSE)).isEmpty();
        assertThat(extract("Ionized Calcium 4.7 mg/dl 4.0-5.2", DetectedReportType.KFT)).isEmpty();
        assertThat(extract("MCH 29.0 pg 26-34", DetectedReportType.CBC))
                .extracting(row -> row.definition().code()).containsExactly("MCH");
        assertThat(extract("Iron (Fe) 108.7 ug/dl 40-180", DetectedReportType.KFT)).isEmpty();
        assertThat(extract("Vitamin B12 193 pg/mL 180-914\nVitamin D 24.62 ng/mL 30-100",
                DetectedReportType.KFT)).isEmpty();
    }

    @Test
    void differentialFragmentsOnDifferentPhysicalRowsAreNotCombined() {
        List<PositionedText> out = new ArrayList<>();
        glyphs(out, "pct-header", "Percent Values", .339475220, .536364649, .445173035, .544290814);
        glyphs(out, "abs-header", "Absolute Values", .611523816, .536364649, .724790890, .544290814);
        for (int index = 0; index < 2; index++) {
            double top = .5632 + index * .05;
            glyphs(out, "label-" + index, index == 0 ? "Basophils count" : "Eosinophils count",
                    .0612, top, .1758, top + .0064);
            glyphs(out, "pct-" + index, index == 0 ? "1.0" : "7.1", .3431, top, .3616, top + .0064);
            glyphs(out, "pct-unit-" + index, "%", .4069, top, .4187, top + .0064);
            glyphs(out, "pct-ref-" + index, "0 - 2", .5129, top, .5395, top + .0064);
            glyphs(out, "abs-" + index, index == 0 ? "0.10" : "0.60", .6133, top + .012, .6392, top + .0184);
            glyphs(out, "abs-unit-" + index, "x10^3/ul", .6783, top + .012, .7392, top + .0184);
            glyphs(out, "abs-ref-" + index, "0 - 0.5", .8376, top + .012, .8827, top + .0184);
        }
        NormalizedDocument document = normalize("CBC PARAMETERS", out);
        assertThat(document.logicalLabRows()).noneMatch(row -> !row.measurementGroups().isEmpty());
        assertThat(extractor.extract(document, DetectedReportType.CBC)).isEmpty();
    }

    private List<PositionedText> cbcDifferentialGeometry() {
        List<PositionedText> values = new ArrayList<>();
        glyphs(values, "pct-header", "Percent Values", .339475220, .536364649, .445173035, .544290814);
        glyphs(values, "abs-header", "Absolute Values", .611523816, .536364649, .724790890, .544290814);
        differential(values, "baso", "Basophils count", "1.0", "0 - 2", "0.10", "", "0 - 0.15", .563219181);
        differential(values, "eos", "Eosinophils count", "7.1", "0.4 - 8", "0.60", "H", "0 - 0.5", .589615731);
        differential(values, "neut", "Neutrophils count", "51.7", "40 - 75", "4.70", "", "2 - 7", .616012318);
        differential(values, "lymph", "Lymphocytes count", "35.4", "20 - 50", "3.20", "", "1 - 4", .642411224);
        differential(values, "mono", "Monocytes count", "4.8", "3 - 10.9", "0.40", "", "0.2 - 1", .668807810);
        return values;
    }

    private void differential(List<PositionedText> out, String id, String label, String percent,
            String percentRange, String absolute, String flag, String absoluteRange, double top) {
        glyphs(out, id + "-label", label, .061190877, top + .00059, .175771393, top + .00750);
        glyphs(out, id + "-pct", percent, .339381146, top + .00104, .365258871, top + .00746);
        glyphs(out, id + "-pct-unit", "%", .406880928, top + .00139, .418708875, top + .00732);
        glyphs(out, id + "-pct-ref", percentRange, .503642776, top, .548719410, top + .00642);
        glyphs(out, id + "-abs", absolute, .613286043, top + .00101, .639163870, top + .00743);
        if (!flag.isBlank()) glyphs(out, id + "-flag", flag, .655237997, top + .00141, .664844014, top + .00763);
        glyphs(out, id + "-abs-unit", "x10^3/ul", .678333194, top + .00004, .739189072, top + .00750);
        glyphs(out, id + "-abs-ref", absoluteRange, .837595440, top, .882672022, top + .00642);
    }

    private List<PositionedText> lipidGeometry() {
        List<PositionedText> out = new ArrayList<>();
        chemistryRow(out, "fasting", "Fasting blood sugar", "90.5", "mg/dl", "70 - 100", .33554);
        glyphs(out, "chol-label", "Serum Total Cholesterol", .066952905, .361518289, .210311605, .367938843);
        glyphs(out, "chol-result", "221", .396213597, .360141833, .422440906, .367729760);
        glyphs(out, "chol-flag", "H", .451952486, .361401586, .463305042, .368756038);
        glyphs(out, "chol-unit", "mg/dl", .628262303, .361684085, .666785621, .368688325);
        for (int index = 0; index < 6; index++)
            glyphs(out, "chol-guide-" + index, index % 2 == 0 ? "Desirable:" : "<200 mg/dL",
                    .79, .3718 + index * .0127, .90, .3792 + index * .0127);
        glyphs(out, "tg-label", "Serum Triglycerides (TG)", .066952905, .442965955, .216192307, .449386509);
        glyphs(out, "tg-result", "103.00", .385285936, .441589535, .433353597, .449177462);
        glyphs(out, "tg-unit", "mg/dL", .625690377, .443131788, .669371082, .450136028);
        for (int index = 0; index < 7; index++)
            glyphs(out, "tg-guide-" + index, index % 2 == 0 ? "Normal:" : "<150 mg/dL",
                    .79, .4532 + index * .0127, .90, .4606 + index * .0127);
        chemistryRow(out, "urea", "Urea in Serum", "23.20", "mg/dL", "15 - 49.2", .5480);
        chemistryRow(out, "bun", "Blood Urea Nitrogen (BUN)", "10.84", "mg/dl", "7 - 22.99", .5730);
        chemistryRow(out, "creatinine", "Creatinine in Serum", "0.68", "mg/dl", "0.32 - 1.3", .5974);
        return out;
    }

    private List<PositionedText> egfrGeometry() {
        List<PositionedText> out = new ArrayList<>();
        chemistryRow(out, "chloride", "Chloride in Plasma", "104.40", "mmol/L", "95 - 115", .26002);
        chemistryRow(out, "calcium", "Calcium (Total)", "9.41", "mg/dl", "8.5 - 10.8", .28446);
        chemistryRow(out, "iron", "Iron (Fe)", "108.7", "ug/dl", "40 - 180", .30891);
        chemistryRow(out, "ratio", "BUN/Creatinine Ratio", "15.9", "mg/dl", "8 - 21", .33335);
        glyphs(out, "egfr-label", "Estimated Glomerular Filtration Rate", .066952905, .354662247, .281957699, .361082801);
        glyphs(out, "egfr-unit-prefix", "ml/min/1.73", .606810088, .355695189, .688212204, .362699429);
        glyphs(out, "egfr-result", "91.2", .394024732, .357953850, .424607572, .365541777);
        glyphs(out, "egfr-prose", "A GFR of 60 or higher is in", .750738286, .356852278, .936703591, .364206730);
        glyphs(out, "egfr-alias", "(eGFR)", .066952905, .365479568, .111271035, .371900122);
        glyphs(out, "egfr-unit-suffix", "m\uFFFD", .638358477, .368278773, .656692421, .375283013);
        glyphs(out, "egfr-prose-2", "the normal range. A GFR", .756261764, .369636609, .931770751, .376991061);
        return out;
    }

    private void chemistryRow(List<PositionedText> out, String id, String label, String result,
            String unit, String reference, double top) {
        glyphs(out, id + "-label", label, .066952905, top + .0015, .228046836, top + .0079);
        glyphs(out, id + "-result", result, .389643568, top, .433353597, top + .0076);
        glyphs(out, id + "-unit", unit, .621714063, top + .0016, .673335297, top + .0086);
        glyphs(out, id + "-reference", reference, .810287079, top, .876657156, top + .0074);
    }

    private void glyphs(List<PositionedText> out, String id, String text,
            double left, double top, double right, double bottom) {
        out.add(new PositionedText(id, text, new BoundingBox(left, top, right, bottom),
                TextGranularity.FRAGMENT, null, null));
    }

    private NormalizedDocument normalize(String text, List<PositionedText> layout) {
        return normalizer.normalize(new ExtractedDocument(text,
                List.of(new ExtractedPage(1, text, new PageLayout(layout))),
                ExtractionSource.NATIVE_PDF, "pdfbox", null));
    }

    private List<ParsedRow> extract(String text, DetectedReportType panel) {
        return extractor.extract(normalizer.normalize(new ExtractedDocument(text,
                List.of(new ExtractedPage(1, text)), ExtractionSource.NATIVE_PDF, "test", null)), panel);
    }

    private void assertValues(List<ParsedRow> rows, Map<String, String> expected) {
        Map<String, String> actual = new LinkedHashMap<>();
        rows.forEach(row -> actual.put(row.definition().code(), row.candidate().rawValueText()));
        assertThat(actual).containsAllEntriesOf(expected);
    }
}
