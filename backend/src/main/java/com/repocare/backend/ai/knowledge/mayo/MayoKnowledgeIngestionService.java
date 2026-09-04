package com.repocare.backend.ai.knowledge.mayo;

import java.nio.file.Path;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class MayoKnowledgeIngestionService {

    private final MayoDocumentExtractor documentExtractor;
    private final MayoPageCleaner pageCleaner;
    private final MayoTestBoundaryDetector testBoundaryDetector;
    private final MayoSectionDetector sectionDetector;
    private final MayoKnowledgeChunker knowledgeChunker;

    public MayoKnowledgeIngestionService(
            MayoDocumentExtractor documentExtractor,
            MayoPageCleaner pageCleaner,
            MayoTestBoundaryDetector testBoundaryDetector,
            MayoSectionDetector sectionDetector,
            MayoKnowledgeChunker knowledgeChunker
    ) {
        this.documentExtractor = documentExtractor;
        this.pageCleaner = pageCleaner;
        this.testBoundaryDetector = testBoundaryDetector;
        this.sectionDetector = sectionDetector;
        this.knowledgeChunker = knowledgeChunker;
    }

    public List<MayoKnowledgeChunk> ingest(
            Path pdfPath,
            MayoSourceDocument sourceDocument,
            String sourceVersion
    ) {
        validate(sourceDocument, sourceVersion);

        List<MayoPage> extractedPages = documentExtractor.extract(pdfPath);
        List<MayoPage> cleanedPages = pageCleaner.cleanPages(extractedPages);
        if (cleanedPages.stream().noneMatch(page -> page.text() != null && !page.text().isBlank())) {
            throw new MayoKnowledgeIngestionException("Mayo PDF contains no usable text after cleaning.");
        }

        List<MayoTestBlock> testBlocks = testBoundaryDetector.detectTests(cleanedPages, sourceDocument);
        if (testBlocks.isEmpty()) {
            throw new MayoKnowledgeIngestionException("No Mayo test blocks could be detected.");
        }

        List<MayoTestBlock> sectionedBlocks = sectionDetector.detectSections(testBlocks, sourceDocument);
        List<MayoKnowledgeChunk> chunks = knowledgeChunker.chunk(sectionedBlocks, sourceDocument, sourceVersion.strip());
        if (chunks.isEmpty()) {
            throw new MayoKnowledgeIngestionException("No Mayo knowledge chunks could be produced.");
        }
        return chunks;
    }

    private void validate(MayoSourceDocument sourceDocument, String sourceVersion) {
        if (sourceDocument == null) {
            throw new MayoKnowledgeIngestionException("Mayo source document is required.");
        }
        if (sourceVersion == null || sourceVersion.isBlank()) {
            throw new MayoKnowledgeIngestionException("Mayo source version is required.");
        }
    }
}
