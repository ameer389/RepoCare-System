package com.repocare.backend.ai.embedding;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.repocare.backend.ai.knowledge.mayo.MayoKnowledgeChunk;
import com.repocare.backend.ai.knowledge.mayo.MayoSourceDocument;
import org.junit.jupiter.api.Test;

class EmbeddingInputFormatterTests {

    private final MayoEmbeddingInputFormatter documentFormatter = new MayoEmbeddingInputFormatter();
    private final QueryEmbeddingInputFormatter queryFormatter = new QueryEmbeddingInputFormatter();

    @Test
    void formatsMayoDocumentWithMeaningfulMetadataOnly() {
        MayoKnowledgeChunk chunk = chunk(
                "chunk-id-123",
                "hash-123",
                "TEST_VERSION",
                "Creatinine, Serum",
                "CLINICAL_INFORMATION",
                "Creatinine is used to assess kidney function.");

        String input = documentFormatter.formatDocument(chunk);

        assertThat(input).isEqualTo(
                "title: Creatinine, Serum - CLINICAL_INFORMATION | text: Creatinine is used to assess kidney function.");
        assertThat(input)
                .doesNotContain("chunk-id-123")
                .doesNotContain("hash-123")
                .doesNotContain("TEST_VERSION")
                .doesNotContain("25")
                .doesNotContain("KFT");
    }

    @Test
    void formatsMayoDocumentDeterministicallyAndNormalizesWhitespace() {
        MayoKnowledgeChunk chunk = chunk(
                "chunk-id",
                "same-content-hash",
                "TEST_VERSION",
                " Creatinine,\n Serum ",
                " CLINICAL\tINFORMATION ",
                " First line.\r\n\r\nSecond\t\tline. ");

        String first = documentFormatter.formatDocument(chunk);
        String second = documentFormatter.formatDocument(chunk);

        assertThat(first).isEqualTo(second);
        assertThat(first).isEqualTo(
                "title: Creatinine, Serum - CLINICAL INFORMATION | text: First line. Second line.");
    }

    @Test
    void usesStableDocumentMetadataFallbacks() {
        MayoKnowledgeChunk chunk = chunk(
                "chunk-id",
                "content-hash",
                "TEST_VERSION",
                "  ",
                null,
                "Useful source text.");

        assertThat(documentFormatter.formatDocument(chunk))
                .isEqualTo("title: none - none | text: Useful source text.");
    }

    @Test
    void rejectsBlankMayoChunkText() {
        MayoKnowledgeChunk chunk = chunk(
                "chunk-id",
                "content-hash",
                "TEST_VERSION",
                "Creatinine",
                "CLINICAL_INFORMATION",
                " \n\t ");

        assertThatThrownBy(() -> documentFormatter.formatDocument(chunk))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Mayo chunk text");
    }

    @Test
    void formatsQueryForQuestionAnswering() {
        assertThat(queryFormatter.format("What does creatinine mean?"))
                .isEqualTo("task: question answering | query: What does creatinine mean?");
    }

    @Test
    void formatsQueryDeterministicallyAndNormalizesWhitespace() {
        String first = queryFormatter.format("  What\r\n does\t creatinine   mean? ");
        String second = queryFormatter.format("What does creatinine mean?");

        assertThat(first).isEqualTo(second);
        assertThat(first).isEqualTo("task: question answering | query: What does creatinine mean?");
    }

    @Test
    void rejectsBlankQuery() {
        assertThatThrownBy(() -> queryFormatter.format(" \n\t "))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Question");
    }

    @Test
    void embeddingInputHashDiffersWhenSameContentHasDifferentEmbeddingInput() {
        MayoKnowledgeChunk first = chunk(
                "first",
                "same-content-hash",
                "TEST_VERSION",
                "Creatinine",
                "CLINICAL_INFORMATION",
                "Same chunk text.");
        MayoKnowledgeChunk second = chunk(
                "second",
                "same-content-hash",
                "TEST_VERSION",
                "Creatinine, Serum",
                "CLINICAL_INFORMATION",
                "Same chunk text.");

        assertThat(first.contentHash()).isEqualTo(second.contentHash());
        assertThat(EmbeddingInputHash.sha256(documentFormatter.formatDocument(first)))
                .isNotEqualTo(EmbeddingInputHash.sha256(documentFormatter.formatDocument(second)));
    }

    private MayoKnowledgeChunk chunk(
            String chunkId,
            String contentHash,
            String sourceVersion,
            String testName,
            String section,
            String text
    ) {
        return new MayoKnowledgeChunk(
                chunkId,
                "MAYO_CLINIC_LABORATORIES",
                MayoSourceDocument.STANDARD,
                sourceVersion,
                "CRE",
                testName,
                section,
                1,
                25,
                26,
                "CREATININE",
                "KFT",
                text,
                contentHash);
    }
}
