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
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class FragmentedChemistryTableRegressionTests {

    private final MedicalReportTextNormalizer normalizer = new MedicalReportTextNormalizer();
    private final ReportRowExtractor extractor = new ReportRowExtractor(new BiomarkerCatalog());

    @Test
    void explicitFragmentedRenalAndBilirubinMeasurementsReachProductionParsing() {
        NormalizedDocument document = normalizer.normalize(document(fragmentedChemistryTable()));

        assertMeasurement(document, DetectedReportType.KFT, "UREA", "22", "mg/dl", "10-45");
        assertMeasurement(document, DetectedReportType.KFT, "CREATININE", "0.9", "mg/dl", "0.5-1.5");
        assertMeasurement(document, DetectedReportType.KFT, "URIC_ACID", "6.5", "mg/dl", "3.5-6.5");
        assertMeasurement(document, DetectedReportType.LFT, "BILIRUBIN_DIRECT", "0.5", "mg/dl", "0-0.3");
        assertMeasurement(document, DetectedReportType.LFT, "BILIRUBIN_INDIRECT", "0.7", "mg/dl", "0-0.8");
    }

    @Test
    void postfix3CanonicalCoordinatesReachAllFiveExpectedBiomarkers() {
        NormalizedDocument document = normalizer.normalize(document(postfix3CanonicalGeometry()));

        assertThat(document.logicalLabRows()).isNotEmpty();
        assertMeasurement(document, DetectedReportType.KFT, "UREA", "22", "mg/dl", "10-45");
        assertMeasurement(document, DetectedReportType.KFT, "CREATININE", "0.9", "mg/dl", "0.5-1.5");
        assertMeasurement(document, DetectedReportType.KFT, "URIC_ACID", "6.5", "mg/dl", "3.5-6.5");
        assertMeasurement(document, DetectedReportType.LFT, "BILIRUBIN_DIRECT", "0.5", "mg/dl", "0-0.3");
        assertMeasurement(document, DetectedReportType.LFT, "BILIRUBIN_INDIRECT", "0.7", "mg/dl", "0-0.8");
    }

    @Test
    void reconstructedRenalFamiliesSatisfyTheExistingKftDetector() {
        NormalizedDocument document = normalizer.normalize(document(fragmentedChemistryTable()));

        assertThat(new PanelDetector().detect(document).detectedPanelTypes())
                .contains(DetectedReportType.KFT);
    }

    @Test
    void fragmentedGeometryDoesNotBroadenAliasesOrRegressCbcMch() {
        List<PositionedText> layout = new ArrayList<>(List.of(
                fragment("parameter-header", "PARAMETER", .06, .10, .11),
                fragment("result-header", "RESULT", .44, .105, .07),
                fragment("unit-header", "UNIT", .59, .107, .06),
                fragment("reference-header", "REFERENCE RANGE", .72, .109, .17)));
        addCustomMeasurement(layout, "prose", "guideline discussion HbA1c", "4.50", "%", "<5.70", .14);
        addCustomMeasurement(layout, "ionized", "Ionized Calcium", "4.7", "mg/dl", "4.0-5.2", .17);
        addCustomMeasurement(layout, "mch", "MCH", "30", "pg", "27-32", .20);
        NormalizedDocument document = normalizer.normalize(document(layout));

        assertThat(extractor.extract(document, DetectedReportType.BLOOD_GLUCOSE)).isEmpty();
        assertThat(extractor.extract(document, DetectedReportType.KFT)).isEmpty();
        assertMeasurement(document, DetectedReportType.CBC, "MCH", "30", "pg", "27-32");
    }

    private void assertMeasurement(NormalizedDocument document, DetectedReportType panel, String code,
            String value, String unit, String reference) {
        assertThat(extractor.extract(document, panel)).filteredOn(row -> row.definition().code().equals(code))
                .singleElement().satisfies(row -> {
                    assertThat(row.candidate().rawValueText()).isEqualTo(value);
                    assertThat(row.candidate().rawUnitText()).isEqualTo(unit);
                    assertThat(row.candidate().rawReferenceRangeText()).isEqualTo(reference);
                });
    }

    private ExtractedDocument document(List<PositionedText> layout) {
        String text = """
                RENAL FUNCTION TEST(RFT)
                Blood Urea
                Serum Creatinine
                Uric Acid
                LIVER FUNCTION TEST
                Direct Bilirubin
                Indirect Bilirubin
                """;
        return new ExtractedDocument(text,
                List.of(new ExtractedPage(1, text, new PageLayout(layout))),
                ExtractionSource.OCR, "synthetic", null);
    }

    private List<PositionedText> fragmentedChemistryTable() {
        List<PositionedText> data = new ArrayList<>(List.of(
                fragment("parameter-header", "PARAMETER", .06, .10, .11),
                fragment("result-header", "RESULT", .44, .105, .07),
                fragment("method-unit-header", "METHUNITS", .56, .107, .11),
                fragment("reference-header", "REFERENCE RANGE", .72, .109, .17)));
        addMeasurement(data, "urea", "Blood Urea", "22", null, "10-45", .14);
        addMeasurement(data, "creatinine", "Serum Creatinine", "0.9", "Alkaline Picrate", "0.5-1.5", .17);
        addMeasurement(data, "urate", "Uric Acid", "6.5", null, "3.5-6.5", .20);
        addMeasurement(data, "direct", "Direct Bilirubin", "0.5", "Diazotized Sulphanilic Acid", "0-0.3", .23);
        addMeasurement(data, "indirect", "Indirect Bilirubin", "0.7", "Caluclated", "0-0.8", .26);
        return data;
    }

    /** Canonical visual cells and normalized coordinates captured in postfix3-MIXED-7.txt. */
    private List<PositionedText> postfix3CanonicalGeometry() {
        return List.of(
                actual("parameter-header", "PARAMETER", .070780, .290116, .174229, .300813),
                actual("result-header", "RESULT", .453116, .296106, .519056, .305520),
                actual("method-unit-header", "METHUNITS", .554749, .297818, .659407, .308087),
                actual("reference-header", "REFERENCE RANGE", .716273, .300385, .879613, .311938),
                actual("renal-heading", "RENAL FUNCTION TEST(RFT)", .068361, .303808, .315185, .319213),

                actual("urea-label", "Blood Urea", .064126, .324347, .150635, .335473),
                actual("urea-result", ": 22", .438596, .332905, .472474, .340180),
                actual("urea-unit", "mg/dl", .598306, .334189, .647308, .344887),
                actual("urea-reference", "10-45", .721718, .336757, .771930, .346170),

                actual("creatinine-label", "Serum Creatinine", .065336, .347026, .205082, .357724),
                actual("creatinine-result", ": 0.9", .436782, .353872, .477314, .362430),
                actual("creatinine-unit", "mg/dl", .598306, .356012, .646098, .366709),
                actual("creatinine-method", "Alkaline Picrate", .062311, .358151, .139141, .365854),
                actual("creatinine-reference", "0.5-1.5", .720508, .358151, .781609, .367565),

                actual("urate-label", "Uric Acid", .061706, .368849, .133696, .378263),
                actual("urate-result", ": 6.5", .436782, .375695, .477314, .383398),
                actual("urate-unit", "mg/dl", .597096, .377407, .645493, .388104),
                actual("urate-reference", "3.5-6.5", .721113, .379974, .780399, .389388),

                actual("glucose-label", "RANDOM BLOOD SUGAR", .065941, .390672, .253479, .401797),
                actual("glucose-result", ": 92", .436177, .397090, .470659, .404792),
                actual("glucose-unit", "mg/dl", .596491, .398802, .644283, .409499),
                actual("glucose-reference", "60-160", .719298, .400941, .777979, .409927),
                actual("liver-heading", "LIVER FUNCTION TEST", .062916, .411211, .259528, .423620),

                actual("total-label", "Total Bilirubin", .059891, .432606, .165759, .442875),
                actual("total-result", ": 1.2", .434967, .439880, .474289, .447154),
                actual("total-unit", "mg/dl", .594676, .441164, .641863, .452289),
                actual("total-method", "Diazotized Sulphanilic Acid", .059891, .442875, .188748, .452289),
                actual("total-reference", "0.21.1", .716878, .444159, .787659, .452717),

                actual("direct-label", "Direct Bilirubin", .061101, .454001, .174229, .464698),
                actual("direct-result", ": 0.5", .433757, .460847, .474289, .468977),
                actual("direct-unit", "mg/dl", .593466, .462987, .641863, .473684),
                actual("direct-method", "Diazotized Sulphanilic Acid", .059286, .465126, .187538, .473684),
                actual("direct-reference", "0-0.3", .716273, .465126, .773140, .474112),

                actual("indirect-label", "Indirect Bilirubin", .060496, .475396, .186933, .486093),
                actual("indirect-result", ": 0.7", .433152, .482670, .471869, .489944),
                actual("indirect-unit", "mg/dl", .593466, .483954, .640653, .495079),
                actual("indirect-method", "Caluclated", .057471, .486521, .111918, .493368),
                actual("indirect-reference", "0-0.8", .715668, .486949, .771930, .495507));
    }

    private void addMeasurement(List<PositionedText> data, String id, String label,
            String value, String method, String reference, double y) {
        data.add(fragment(id + "-label", label, .06, y, .18));
        data.add(fragment(id + "-result", ": " + value, .44, y + .007, .05));
        data.add(fragment(id + "-unit", "mg/dl", .59, y + .009, .06));
        if (method != null) {
            data.add(fragment(id + "-method", method, .06, y + .011, .20));
        }
        data.add(fragment(id + "-reference", reference, .72, y + .011, .09));
    }

    private void addCustomMeasurement(List<PositionedText> data, String id, String label,
            String value, String unit, String reference, double y) {
        data.add(fragment(id + "-label", label, .06, y, .26));
        data.add(fragment(id + "-result", ": " + value, .44, y + .007, .05));
        data.add(fragment(id + "-unit", unit, .59, y + .009, .06));
        data.add(fragment(id + "-reference", reference, .72, y + .011, .09));
    }

    private PositionedText fragment(String id, String text, double x, double y, double width) {
        return new PositionedText(id, text, new BoundingBox(x, y, x + width, y + .01),
                TextGranularity.TOKEN, null, null);
    }

    private PositionedText actual(String id, String text, double left, double top, double right, double bottom) {
        return new PositionedText(id, text, new BoundingBox(left, top, right, bottom),
                TextGranularity.TOKEN, null, null);
    }
}
