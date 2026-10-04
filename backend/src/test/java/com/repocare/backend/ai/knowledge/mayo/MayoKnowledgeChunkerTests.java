package com.repocare.backend.ai.knowledge.mayo;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class MayoKnowledgeChunkerTests {

    @Test
    void exposesLockedDefaultWordAndOverlapConfiguration() {
        assertThat(MayoIngestionDefaults.MAX_WORDS).isEqualTo(500);
        assertThat(MayoIngestionDefaults.OVERLAP_WORDS).isEqualTo(75);
    }

    @Test
    void shortSectionRemainsOneChunkWithSourceMetadataAndNullPanelMappings() {
        MayoKnowledgeChunker chunker = new MayoKnowledgeChunker(20, 3);

        List<MayoKnowledgeChunk> chunks = chunker.chunk(
                List.of(testBlock("ALT", "Alanine Aminotransferase", List.of(
                        section("USEFUL_FOR", line("Useful For", 1), line("Evaluating liver injury.", 1))))),
                MayoSourceDocument.STANDARD,
                "TEST_VERSION");

        assertThat(chunks).hasSize(1);
        MayoKnowledgeChunk chunk = chunks.get(0);
        assertThat(chunk.source()).isEqualTo("MAYO_CLINIC_LABORATORIES");
        assertThat(chunk.sourceDocument()).isEqualTo(MayoSourceDocument.STANDARD);
        assertThat(chunk.sourceVersion()).isEqualTo("TEST_VERSION");
        assertThat(chunk.testId()).isEqualTo("ALT");
        assertThat(chunk.section()).isEqualTo("USEFUL_FOR");
        assertThat(chunk.chunkPart()).isEqualTo(1);
        assertThat(chunk.biomarkerCode()).isNull();
        assertThat(chunk.panel()).isNull();
    }

    @Test
    void longSectionSplitsWithOverlapOnlyWithinSameSection() {
        MayoKnowledgeChunker chunker = new MayoKnowledgeChunker(5, 2);
        MayoTestBlock block = testBlock("ALT", "Alanine Aminotransferase", List.of(
                section(
                        "INTERPRETATION",
                        line("one two three four five", 10),
                        line("six seven eight nine ten", 10),
                        line("eleven twelve thirteen", 10)),
                section("REFERENCE_VALUES", line("range starts fresh", 11))));

        List<MayoKnowledgeChunk> chunks = chunker.chunk(
                List.of(block),
                MayoSourceDocument.INTERPRETIVE,
                "TEST_VERSION");

        List<MayoKnowledgeChunk> interpretationChunks = chunks.stream()
                .filter(chunk -> "INTERPRETATION".equals(chunk.section()))
                .toList();
        MayoKnowledgeChunk referenceChunk = chunks.stream()
                .filter(chunk -> "REFERENCE_VALUES".equals(chunk.section()))
                .findFirst()
                .orElseThrow();

        assertThat(interpretationChunks).hasSizeGreaterThan(1);
        assertThat(interpretationChunks.get(1).text()).startsWith("four five");
        assertThat(interpretationChunks.get(2).text()).startsWith("seven eight");
        assertThat(referenceChunk.text()).doesNotContain("twelve thirteen");
        assertThat(referenceChunk.chunkPart()).isEqualTo(1);
    }

    @Test
    void overlapNeverCrossesTests() {
        MayoKnowledgeChunker chunker = new MayoKnowledgeChunker(5, 2);

        List<MayoKnowledgeChunk> chunks = chunker.chunk(
                List.of(
                        testBlock("ALT", "Alanine Aminotransferase", List.of(
                                section("USEFUL_FOR", line("alpha beta gamma delta epsilon", 1), line("zeta eta theta", 1)))),
                        testBlock("AST", "Aspartate Aminotransferase", List.of(
                                section("USEFUL_FOR", line("new test begins here", 2))))),
                MayoSourceDocument.STANDARD,
                "TEST_VERSION");

        MayoKnowledgeChunk astChunk = chunks.stream()
                .filter(chunk -> "AST".equals(chunk.testId()))
                .findFirst()
                .orElseThrow();
        assertThat(astChunk.text()).isEqualTo("new test begins here");
    }

    @Test
    void pageStartAndPageEndReflectContributingChunkLines() {
        MayoKnowledgeChunker chunker = new MayoKnowledgeChunker(50, 5);

        List<MayoKnowledgeChunk> chunks = chunker.chunk(
                List.of(testBlock("CRE", "Creatinine", List.of(
                        section("CLINICAL_INFORMATION", line("Clinical Information", 20), line("Page twenty content.", 20), line("Page twenty one content.", 21))))),
                MayoSourceDocument.STANDARD,
                "TEST_VERSION");

        assertThat(chunks).hasSize(1);
        assertThat(chunks.get(0).pageStart()).isEqualTo(20);
        assertThat(chunks.get(0).pageEnd()).isEqualTo(21);
    }

    @Test
    void zeroOverlapStartsNextChunkWithoutPreviousTextOrPageProvenance() {
        MayoKnowledgeChunker chunker = new MayoKnowledgeChunker(5, 0);

        List<MayoKnowledgeChunk> chunks = chunker.chunk(
                List.of(testBlock("DHVD", "1,25-Dihydroxyvitamin D, Serum", List.of(
                        section(
                                "CLINICAL_INFORMATION",
                                line("one two three four five", 20),
                                line("six seven eight nine ten", 21))))),
                MayoSourceDocument.INTERPRETIVE,
                "TEST_VERSION");

        assertThat(chunks).hasSize(2);
        assertThat(chunks.get(1).text()).isEqualTo("six seven eight nine ten");
        assertThat(chunks.get(1).pageStart()).isEqualTo(21);
        assertThat(chunks.get(1).pageEnd()).isEqualTo(21);
    }

    @Test
    void overlapCarriesPageProvenanceIntoNextChunkAcrossPages() {
        MayoKnowledgeChunker chunker = new MayoKnowledgeChunker(6, 2);

        List<MayoKnowledgeChunk> chunks = chunker.chunk(
                List.of(testBlock("DHVD", "1,25-Dihydroxyvitamin D, Serum", List.of(
                        section(
                                "CLINICAL_INFORMATION",
                                line("one two three four", 20),
                                line("five six seven eight", 21))))),
                MayoSourceDocument.INTERPRETIVE,
                "TEST_VERSION");

        assertThat(chunks).hasSize(2);
        assertThat(chunks.get(1).text()).startsWith("three four");
        assertThat(chunks.get(1).pageStart()).isEqualTo(20);
        assertThat(chunks.get(1).pageEnd()).isEqualTo(21);
    }

    @Test
    void splitChunksRespectConfiguredMaximumWords() {
        MayoKnowledgeChunker chunker = new MayoKnowledgeChunker(6, 2);

        List<MayoKnowledgeChunk> chunks = chunker.chunk(
                List.of(testBlock("DHVD", "1,25-Dihydroxyvitamin D, Serum", List.of(
                        section(
                                "INTERPRETATION",
                                line("one two three four", 1),
                                line("five six seven eight", 1),
                                line("nine ten eleven twelve", 1))))),
                MayoSourceDocument.INTERPRETIVE,
                "TEST_VERSION");

        assertThat(chunks).allSatisfy(chunk ->
                assertThat(chunk.text().split("\\s+")).hasSizeLessThanOrEqualTo(6));
    }

    @Test
    void contentHashAndChunkIdAreStableAndChangeWithContent() {
        MayoKnowledgeChunker chunker = new MayoKnowledgeChunker(50, 5);
        MayoTestBlock original = testBlock("ALT", "Alanine Aminotransferase", List.of(
                section("USEFUL_FOR", line("Useful For", 1), line("Original content.", 1))));
        MayoTestBlock changed = testBlock("ALT", "Alanine Aminotransferase", List.of(
                section("USEFUL_FOR", line("Useful For", 1), line("Changed content.", 1))));

        MayoKnowledgeChunk first = chunker.chunk(List.of(original), MayoSourceDocument.STANDARD, "TEST_VERSION").get(0);
        MayoKnowledgeChunk second = chunker.chunk(List.of(original), MayoSourceDocument.STANDARD, "TEST_VERSION").get(0);
        MayoKnowledgeChunk different = chunker.chunk(List.of(changed), MayoSourceDocument.STANDARD, "TEST_VERSION").get(0);

        assertThat(second.contentHash()).isEqualTo(first.contentHash());
        assertThat(second.chunkId()).isEqualTo(first.chunkId());
        assertThat(different.contentHash()).isNotEqualTo(first.contentHash());
        assertThat(different.chunkId()).isNotEqualTo(first.chunkId());
    }

    @Test
    void chunkIdIncludesPageRangeToAvoidRealDuplicateContentCollisions() {
        MayoKnowledgeChunker chunker = new MayoKnowledgeChunker(50, 5);
        MayoTestBlock pageOne = testBlock("DHVD", "1,25-Dihydroxyvitamin D, Serum", List.of(
                section("SPECIMEN_REQUIREMENTS", line("Specimen Requirements:", 1))));
        MayoTestBlock pageTwo = testBlock("DHVD", "1,25-Dihydroxyvitamin D, Serum", List.of(
                section("SPECIMEN_REQUIREMENTS", line("Specimen Requirements:", 2))));

        List<MayoKnowledgeChunk> chunks = chunker.chunk(
                List.of(pageOne, pageTwo),
                MayoSourceDocument.STANDARD,
                "TEST_VERSION");

        assertThat(chunks).hasSize(2);
        assertThat(chunks).extracting(MayoKnowledgeChunk::contentHash).containsOnly(chunks.get(0).contentHash());
        assertThat(chunks).extracting(MayoKnowledgeChunk::chunkId).doesNotHaveDuplicates();
    }

    @Test
    void chunkIdIncludesSectionOccurrenceToAvoidRepeatedSectionCollisions() {
        MayoKnowledgeChunker chunker = new MayoKnowledgeChunker(50, 5);
        MayoTestBlock repeatedSections = testBlock("DHVD", "1,25-Dihydroxyvitamin D, Serum", List.of(
                section("SPECIMEN_REQUIREMENTS", line("Specimen Requirements:", 1)),
                section("SPECIMEN_REQUIREMENTS", line("Specimen Requirements:", 1))));

        List<MayoKnowledgeChunk> chunks = chunker.chunk(
                List.of(repeatedSections),
                MayoSourceDocument.STANDARD,
                "TEST_VERSION");

        assertThat(chunks).hasSize(2);
        assertThat(chunks).extracting(MayoKnowledgeChunk::contentHash).containsOnly(chunks.get(0).contentHash());
        assertThat(chunks).extracting(MayoKnowledgeChunk::chunkId).doesNotHaveDuplicates();
    }

    private MayoTestBlock testBlock(String testId, String testName, List<MayoSection> sections) {
        List<MayoTextLine> lines = sections.stream()
                .flatMap(section -> section.lines().stream())
                .toList();
        return new MayoTestBlock(testId, testName, lines, sections);
    }

    private MayoSection section(String section, MayoTextLine... lines) {
        return new MayoSection(section, List.of(lines));
    }

    private MayoTextLine line(String text, int pageNumber) {
        return new MayoTextLine(text, pageNumber);
    }
}
