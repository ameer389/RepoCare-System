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

class CbcNormalAbnormalTableRegressionTests {

    @Test
    void rowPreservingNativeTextSupportsMutuallyExclusiveNormalAndAbnormalResultColumns() {
        String text = """
                Test Normal Abnormal Flag Units Reference Range
                White Blood Cell (WBC) 6.9 K/mcL 4.8-10.8
                Red Blood Cell (RBC) 1.8 L M/mcL 4.7-6.1
                Hemoglobin (HB/Hgb)) 6.5 L** g/dL 14.0-18.0
                Hematocrit (HCT) 19.5 L** % 42-52
                Mean Cell Volume (MCV) 109.6 H fL 80-100
                Mean Cell Hemoglobin (MCH) 36.5 H pg 27-32
                Mean Cell Hb Conc (MCHC) 33.3 g/dL 32-36
                Red Cell Dist Width (RDW) 16.0 H % 11.5-14.5
                Platelet count 180 K/mcL 150-450
                Mean Platelet Volume 7.9 fL 7.5-11
                WBC Differential
                Neutrophil (Neut) 50 % 33-73
                Lymphocyte (Lymph) 36 % 13-52
                Monocyte (Mono) 8 % 0-10
                Eosinophil (Eos) 5 % 0-5
                Basophil (Baso) 1 % 0-2
                Neutrophil, Absolute 3.5 K/mcL 1.8-7.8
                Lymphocyte, Absolute 2.5 K/mcL 1.0-4.8
                Monocyte, Absolute 0.6 K/mcL 0-0.8
                Eosinophil, Absolute 0.4 K/mcL 0-0.45
                Basophil, Absolute 0.1 K/mcL 0-0.2
                """;
        var normalized = new MedicalReportTextNormalizer().normalize(new ExtractedDocument(text,
                List.of(new ExtractedPage(1, text)), ExtractionSource.NATIVE_PDF, "synthetic", null));
        var rows = new ReportRowExtractor(new BiomarkerCatalog()).extract(normalized, DetectedReportType.CBC);
        var result = new StructuredReportPipeline().structure(rows.stream().map(ParsedRow::candidate).toList(),
                Set.of(DetectedReportType.CBC), new DemographicContext(null, null));

        assertThat(result.biomarkers().stream().filter(b -> b.value() != null)).hasSize(20);
        assertMeasurement(result.biomarkers(), "WBC", "6.9", "10^3/µL", "4.8", "10.8", "NORMAL");
        assertMeasurement(result.biomarkers(), "RBC", "1.8", "10^6/µL", "4.7", "6.1", "LOW");
        assertMeasurement(result.biomarkers(), "HGB", "6.5", "g/dL", "14.0", "18.0", "LOW");
        assertMeasurement(result.biomarkers(), "HCT", "19.5", "%", "42", "52", "LOW");
        assertMeasurement(result.biomarkers(), "RDW_CV", "16.0", "%", "11.5", "14.5", "HIGH");
        assertMeasurement(result.biomarkers(), "PLT", "180", "10^3/µL", "150", "450", "NORMAL");
        assertMeasurement(result.biomarkers(), "NEUT_ABS", "3.5", "10^3/µL", "1.8", "7.8", "NORMAL");
        assertMeasurement(result.biomarkers(), "LYMPH_ABS", "2.5", "10^3/µL", "1.0", "4.8", "NORMAL");
        assertMeasurement(result.biomarkers(), "MONO_ABS", "0.6", "10^3/µL", "0", "0.8", "NORMAL");
        assertMeasurement(result.biomarkers(), "EOS_ABS", "0.4", "10^3/µL", "0", "0.45", "NORMAL");
        assertMeasurement(result.biomarkers(), "BASO_ABS", "0.1", "10^3/µL", "0", "0.2", "NORMAL");
    }

    private void assertMeasurement(List<StructuredBiomarker> biomarkers, String code, String value, String unit,
            String minimum, String maximum, String flag) {
        StructuredBiomarker actual = biomarkers.stream().filter(b -> b.code().equals(code)).findFirst().orElseThrow();
        assertThat(actual.value()).isEqualByComparingTo(value);
        assertThat(actual.unit()).isEqualTo(unit);
        assertThat(actual.referenceMin()).isEqualByComparingTo(minimum);
        assertThat(actual.referenceMax()).isEqualByComparingTo(maximum);
        assertThat(actual.flag()).isEqualTo(flag);
        assertThat(actual.usable()).isTrue();
    }
}
