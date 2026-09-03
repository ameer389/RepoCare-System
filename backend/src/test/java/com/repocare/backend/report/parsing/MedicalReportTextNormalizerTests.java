package com.repocare.backend.report.parsing;

import static org.assertj.core.api.Assertions.assertThat;

import com.repocare.backend.report.extraction.ExtractedDocument;
import com.repocare.backend.report.extraction.ExtractedPage;
import com.repocare.backend.report.extraction.ExtractionSource;
import java.util.List;
import org.junit.jupiter.api.Test;

class MedicalReportTextNormalizerTests {

    private final MedicalReportTextNormalizer normalizer = new MedicalReportTextNormalizer();

    @Test
    void preservesPagesLinesAndOrderWithoutMergingRows() {
        ExtractedDocument document = document("CBC\nHGB 14.1 g/dL", "Lipid Profile\nHDL 51 mg/dL");

        NormalizedDocument normalized = normalizer.normalize(document);

        assertThat(normalized.pages()).hasSize(2);
        assertThat(normalized.lines()).extracting(NormalizedLine::pageNumber).containsExactly(1, 1, 2, 2);
        assertThat(normalized.lines()).extracting(NormalizedLine::lineNumber).containsExactly(1, 2, 1, 2);
        assertThat(normalized.lines()).extracting(NormalizedLine::text)
                .containsExactly("CBC", "HGB 14.1 g/dL", "Lipid Profile", "HDL 51 mg/dL");
    }

    @Test
    void normalizesWhitespaceDashesAndOperatorsWhilePreservingMedicalSymbols() {
        ExtractedDocument document = document("RDW\u00a0CV 13.2 %\nLDL/HDL Ratio 2.1\nNEUT# \u2265 1.5 10^3/\u00b5L\nHGB 14,1 g/dL\nA\u2013G Ratio <= 2.0");

        NormalizedDocument normalized = normalizer.normalize(document);

        assertThat(normalized.lines()).extracting(NormalizedLine::text)
                .containsExactly("RDW CV 13.2 %", "LDL/HDL Ratio 2.1", "NEUT# >= 1.5 10^3/\u03bcL", "HGB 14,1 g/dL", "A-G Ratio <= 2.0");
    }

    private ExtractedDocument document(String... pages) {
        List<ExtractedPage> extractedPages = java.util.stream.IntStream.range(0, pages.length)
                .mapToObj(index -> new ExtractedPage(index + 1, pages[index]))
                .toList();
        return new ExtractedDocument(String.join("\n", pages), extractedPages, ExtractionSource.NATIVE_PDF, null, null);
    }
}
