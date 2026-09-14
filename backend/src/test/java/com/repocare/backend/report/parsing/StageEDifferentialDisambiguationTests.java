package com.repocare.backend.report.parsing;

import static org.assertj.core.api.Assertions.assertThat;

import com.repocare.backend.firebase.document.DetectedReportType;
import com.repocare.backend.report.extraction.ExtractedDocument;
import com.repocare.backend.report.extraction.ExtractedPage;
import com.repocare.backend.report.extraction.ExtractionSource;
import com.repocare.backend.report.rules.BiomarkerCatalog;
import com.repocare.backend.report.rules.DemographicContext;
import com.repocare.backend.report.structured.StructuredBiomarker;
import com.repocare.backend.report.structured.StructuredReportPipeline;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class StageEDifferentialDisambiguationTests {

    private final MedicalReportTextNormalizer normalizer = new MedicalReportTextNormalizer();
    private final ReportRowExtractor extractor = new ReportRowExtractor(new BiomarkerCatalog());

    @ParameterizedTest
    @CsvSource({
            "Neutrophils, NEUT_PCT",
            "Lymphocytes, LYMPH_PCT",
            "Monocytes, MONO_PCT",
            "Eosinophils, EOS_PCT",
            "Basophils, BASO_PCT"
    })
    void percentageUnitKeepsPercentageDifferentialCode(String label, String expectedCode) {
        ParsedRow row = extract(label + " 41.6 %");

        assertThat(row.definition().code()).isEqualTo(expectedCode);
        assertThat(structure(row, expectedCode).value()).isEqualByComparingTo("41.6");
    }

    @ParameterizedTest
    @CsvSource({
            "Neutrophils, NEUT_ABS",
            "Lymphocytes, LYMPH_ABS",
            "Monocytes, MONO_ABS",
            "Eosinophils, EOS_ABS",
            "Basophils, BASO_ABS"
    })
    void supportedCountUnitSelectsAbsoluteDifferentialCode(String label, String expectedCode) {
        ParsedRow row = extract(label + " 2.16 10*9/L");

        assertThat(row.definition().code()).isEqualTo(expectedCode);
        StructuredBiomarker biomarker = structure(row, expectedCode);
        assertThat(biomarker.value()).isEqualByComparingTo("2.16");
        assertThat(biomarker.unit()).isEqualTo("10^3/µL");
    }

    @ParameterizedTest
    @ValueSource(strings = {"Neutrophils 2.16", "Neutrophils 2.16 widgets"})
    void missingOrUnknownUnitPreservesConservativePercentageAlias(String text) {
        assertThat(extract(text).definition().code()).isEqualTo("NEUT_PCT");
    }

    private ParsedRow extract(String text) {
        NormalizedDocument document = normalizer.normalize(new ExtractedDocument(text,
                List.of(new ExtractedPage(1, text)), ExtractionSource.NATIVE_PDF, null, null));
        return extractor.extract(document, DetectedReportType.CBC).get(0);
    }

    private StructuredBiomarker structure(ParsedRow row, String code) {
        return new StructuredReportPipeline().structure(List.of(row.candidate()), Set.of(DetectedReportType.CBC),
                        new DemographicContext(null, null)).biomarkers().stream()
                .filter(biomarker -> biomarker.code().equals(code))
                .findFirst().orElseThrow();
    }
}
