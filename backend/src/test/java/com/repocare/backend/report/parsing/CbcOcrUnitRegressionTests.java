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
import org.junit.jupiter.api.Test;

class CbcOcrUnitRegressionTests {

    private final MedicalReportTextNormalizer normalizer = new MedicalReportTextNormalizer();
    private final ReportRowExtractor extractor = new ReportRowExtractor(new BiomarkerCatalog());

    @Test
    void commonGramPerDeciliterSpellingsNormalizeWithoutChangingValues() {
        assertBiomarker("Hemoglobin 13.6 gms/dl 13-16", "HGB",
                "13.6", "g/dL", "13", "16", "NORMAL");
        assertBiomarker("MCHC 32.4 gm/dl 32-36", "MCHC",
                "32.4", "g/dL", "32", "36", "NORMAL");
    }

    @Test
    void millionPerCubicMillimeterIsCanonicalRbcWithoutScaling() {
        assertBiomarker("Erythrocyte (RBC) Count 4.20 mil./cmm 4.5-6.5", "RBC",
                "4.20", "10^6/µL", "4.5", "6.5", "LOW");
    }

    @Test
    void rawCellCountsScaleValueAndReportReferenceTogether() {
        assertBiomarker("Total Leucocytes (WBC) Count 11300 /uL 4000-10000", "WBC",
                "11.3", "10^3/µL", "4", "10", "HIGH");
        assertBiomarker("Absolute Neutrophils Count 6102 /c.mm 2000-7000", "NEUT_ABS",
                "6.102", "10^3/µL", "2", "7", "NORMAL");
        assertBiomarker("Absolute Lymphocyte Count 3842 /c.mm 1000-3000", "LYMPH_ABS",
                "3.842", "10^3/µL", "1", "3", "HIGH");
        assertBiomarker("Absolute Monocyte Count 678 /cmm 200-1000", "MONO_ABS",
                "0.678", "10^3/µL", "0.2", "1", "NORMAL");
        assertBiomarker("Absolute Eosinophil Count 565 /cmm. 20-500", "EOS_ABS",
                "0.565", "10^3/µL", "0.02", "0.5", "HIGH");
        assertBiomarker("Platelet Count 258000 /cmm. 150000-450000", "PLT",
                "258", "10^3/µL", "150", "450", "NORMAL");
    }

    @Test
    void existingCanonicalAndSiCountUnitsRemainUnscaled() {
        assertBiomarker("WBC 5.20 10^3/uL 3.77-11.70", "WBC",
                "5.20", "10^3/µL", "3.77", "11.70", "NORMAL");
        assertBiomarker("WBC 5.20 10^9/L 3.77-11.70", "WBC",
                "5.20", "10^3/µL", "3.77", "11.70", "NORMAL");
    }

    private void assertBiomarker(String line, String code, String value, String unit,
                                 String referenceMin, String referenceMax, String flag) {
        ExtractedDocument extracted = new ExtractedDocument(line, List.of(new ExtractedPage(1, line)),
                ExtractionSource.OCR, "synthetic", null);
        NormalizedDocument document = normalizer.normalize(extracted);
        List<ParsedRow> rows = extractor.extract(document, DetectedReportType.CBC);
        var result = new StructuredReportPipeline().structure(rows.stream().map(ParsedRow::candidate).toList(),
                Set.of(DetectedReportType.CBC), new DemographicContext(null, null));
        StructuredBiomarker biomarker = result.biomarkers().stream()
                .filter(candidate -> candidate.code().equals(code))
                .findFirst().orElseThrow();

        assertThat(biomarker.value()).isEqualByComparingTo(value);
        assertThat(biomarker.unit()).isEqualTo(unit);
        assertThat(biomarker.referenceMin()).isEqualByComparingTo(referenceMin);
        assertThat(biomarker.referenceMax()).isEqualByComparingTo(referenceMax);
        assertThat(biomarker.flag()).isEqualTo(flag);
        assertThat(biomarker.usable()).isTrue();
    }
}
