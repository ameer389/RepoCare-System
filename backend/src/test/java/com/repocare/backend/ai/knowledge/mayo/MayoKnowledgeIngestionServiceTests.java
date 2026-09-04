package com.repocare.backend.ai.knowledge.mayo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class MayoKnowledgeIngestionServiceTests {

    @Test
    void orchestratesExtractionCleaningDetectionChunkingAndIsIdempotent() {
        MayoKnowledgeIngestionService service = serviceWithPages(List.of(
                new MayoPage(
                        1,
                        """
                        DHVD 1,25-Dihydroxyvitamin D, Serum
                        8822
                        Clinical Information:
                        Evaluating liver injury.
                        Current as of September 4, 2026 12:55 am CDT 800-533-1710 or 507-266-5700 or mayocliniclabs.com Page 1
                        """),
                new MayoPage(
                        2,
                        """
                        Reference Values:
                        ALT 32 U/L
                        Reference Values 7-55 U/L
                        Current as of September 4, 2026 12:55 am CDT 800-533-1710 or 507-266-5700 or mayocliniclabs.com Page 2
                        """),
                new MayoPage(
                        3,
                        """
                        CREA Creatinine, Serum
                        11352
                        Clinical Information:
                        Creatinine 0.9 mg/dL
                        < 2.0
                        Current as of September 4, 2026 12:55 am CDT 800-533-1710 or 507-266-5700 or mayocliniclabs.com Page 3
                        """)));

        List<MayoKnowledgeChunk> first = service.ingest(Path.of("ignored.pdf"), MayoSourceDocument.INTERPRETIVE, "TEST_VERSION");
        List<MayoKnowledgeChunk> second = service.ingest(Path.of("ignored.pdf"), MayoSourceDocument.INTERPRETIVE, "TEST_VERSION");

        assertThat(second).isEqualTo(first);
        assertThat(first).extracting(MayoKnowledgeChunk::testName)
                .containsExactly(
                        "1,25-Dihydroxyvitamin D, Serum",
                        "1,25-Dihydroxyvitamin D, Serum",
                        "1,25-Dihydroxyvitamin D, Serum",
                        "Creatinine, Serum",
                        "Creatinine, Serum");
        assertThat(first).extracting(MayoKnowledgeChunk::testId)
                .containsExactly("DHVD", "DHVD", "DHVD", "CREA", "CREA");
        assertThat(first).extracting(MayoKnowledgeChunk::chunkPart).containsExactly(1, 1, 1, 1, 1);
        MayoKnowledgeChunk referenceValues = first.stream()
                .filter(chunk -> "REFERENCE_VALUES".equals(chunk.section()))
                .findFirst()
                .orElseThrow();
        assertThat(referenceValues.pageStart()).isEqualTo(2);
        assertThat(referenceValues.pageEnd()).isEqualTo(2);
        assertThat(referenceValues.text()).contains("ALT 32 U/L");
        assertThat(referenceValues.text()).contains("Reference Values 7-55 U/L");
    }

    @Test
    void rejectsBlankSourceVersionAndNullSourceDocument() {
        MayoKnowledgeIngestionService service = serviceWithPages(List.of(new MayoPage(
                1,
                """
                DHVD 1,25-Dihydroxyvitamin D, Serum
                8822
                Specimen Requirements:
                Content.
                """)));

        assertThatThrownBy(() -> service.ingest(Path.of("ignored.pdf"), MayoSourceDocument.STANDARD, " "))
                .isInstanceOf(MayoKnowledgeIngestionException.class)
                .hasMessage("Mayo source version is required.");
        assertThatThrownBy(() -> service.ingest(Path.of("ignored.pdf"), null, "TEST_VERSION"))
                .isInstanceOf(MayoKnowledgeIngestionException.class)
                .hasMessage("Mayo source document is required.");
    }

    @Test
    void rejectsZeroUsableChunksAfterParsing() {
        MayoKnowledgeIngestionService service = serviceWithPages(List.of(new MayoPage(
                1,
                "No reliable test marker here.")));

        assertThatThrownBy(() -> service.ingest(Path.of("ignored.pdf"), MayoSourceDocument.STANDARD, "TEST_VERSION"))
                .isInstanceOf(MayoKnowledgeIngestionException.class)
                .hasMessage("No Mayo test blocks could be detected.");
    }

    @Test
    void trimmedSourceVersionIsUsedInChunks() {
        MayoKnowledgeIngestionService service = serviceWithPages(List.of(new MayoPage(
                1,
                """
                DHVD 1,25-Dihydroxyvitamin D, Serum
                8822
                Specimen Requirements:
                Content.
                """)));

        List<MayoKnowledgeChunk> chunks = service.ingest(Path.of("ignored.pdf"), MayoSourceDocument.STANDARD, " TEST_VERSION ");

        assertThat(chunks).extracting(MayoKnowledgeChunk::sourceVersion).containsOnly("TEST_VERSION");
    }

    private MayoKnowledgeIngestionService serviceWithPages(List<MayoPage> pages) {
        MayoDocumentExtractor extractor = ignored -> pages;
        return new MayoKnowledgeIngestionService(
                extractor,
                new MayoPageCleaner(),
                new MayoTestBoundaryDetector(),
                new MayoSectionDetector(),
                new MayoKnowledgeChunker());
    }
}
