package com.repocare.backend.report.testkit;

import static org.assertj.core.api.Assertions.assertThat;

import com.repocare.backend.firebase.document.BiomarkerDocument;
import com.repocare.backend.report.extraction.ExtractionSource;
import com.repocare.backend.report.rules.DemographicContext;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Renders every synthetic Health Summary kit spec in memory and checks that the production
 * native-PDF parsing path produces the expected biomarkers. Writes no files.
 */
class HealthSummaryPdfKitTests {

    static final DemographicContext KIT_DEMOGRAPHICS = new DemographicContext(30, null);

    private final SyntheticLabReportPdfRenderer renderer = new SyntheticLabReportPdfRenderer();
    private final SyntheticLabReportParsing parsing = new SyntheticLabReportParsing();

    @Test
    void kitShipsAllPlannedSpecs() {
        assertThat(SyntheticLabReportSpec.loadAll()).extracting(SyntheticLabReportSpec::id)
                .containsExactlyInAnyOrder(
                        "LIPID_NORMAL", "LIPID_HIGH", "LIPID_DIRECT_BOUNDED",
                        "GLUCOSE_NORMAL", "GLUCOSE_PREDIABETES", "GLUCOSE_DIAGNOSTIC", "GLUCOSE_DIABETIC_7_5",
                        "FASTING_ONLY", "CBC_NORMAL", "CBC_3_FLAGS");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("specs")
    void specParsesThroughNativePdfPathAsExpected(SyntheticLabReportSpec spec) {
        SyntheticLabReportParsing.Result result = parsing.parse(renderer.render(spec), KIT_DEMOGRAPHICS);

        assertThat(result.source()).isEqualTo(ExtractionSource.NATIVE_PDF);
        assertThat(result.nativeTextUsable()).isTrue();
        assertThat(result.detectedPanels()).containsExactlyInAnyOrderElementsOf(spec.expectedPanels());
        assertThat(result.measuredBiomarkers()).extracting(BiomarkerDocument::code)
                .containsExactlyInAnyOrderElementsOf(spec.expected().stream().map(SyntheticLabReportSpec.Expected::code).toList());
        for (SyntheticLabReportSpec.Expected expected : spec.expected()) {
            BiomarkerDocument actual = find(result.measuredBiomarkers(), expected.code());
            assertThat(actual.value()).as(expected.code() + " value").isEqualTo(expected.value());
            assertThat(actual.valueComparator()).as(expected.code() + " comparator").isEqualTo(expected.comparator());
            assertThat(actual.flag()).as(expected.code() + " flag").isEqualTo(expected.flag());
        }
    }

    static Stream<Arguments> specs() {
        return SyntheticLabReportSpec.loadAll().stream().map(spec -> Arguments.of(Named.of(spec.id(), spec)));
    }

    private BiomarkerDocument find(List<BiomarkerDocument> biomarkers, String code) {
        return biomarkers.stream().filter(biomarker -> biomarker.code().equals(code)).findFirst().orElseThrow();
    }
}
