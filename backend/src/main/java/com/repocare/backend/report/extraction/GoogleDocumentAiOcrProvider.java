package com.repocare.backend.report.extraction;

import com.google.api.gax.rpc.ApiException;
import com.google.cloud.documentai.v1.Document;
import com.google.cloud.documentai.v1.DocumentProcessorServiceClient;
import com.google.cloud.documentai.v1.ProcessRequest;
import com.google.cloud.documentai.v1.ProcessResponse;
import com.google.cloud.documentai.v1.RawDocument;
import com.google.protobuf.ByteString;
import com.repocare.backend.report.GoogleDocumentAiOcrProperties;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(
        prefix = "repocare.medical-reports.extraction.google-document-ai",
        name = "enabled",
        havingValue = "true")
public class GoogleDocumentAiOcrProvider implements OcrProvider {

    static final String PROVIDER_NAME = "Google Document AI";

    private final GoogleDocumentAiOcrProperties properties;
    private final Function<ProcessRequest, ProcessResponse> processDocument;
    private final GoogleDocumentAiLayoutTextRenderer layoutTextRenderer;

    @Autowired
    public GoogleDocumentAiOcrProvider(
            GoogleDocumentAiOcrProperties properties,
            DocumentProcessorServiceClient client
    ) {
        this(properties, client::processDocument);
    }

    GoogleDocumentAiOcrProvider(
            GoogleDocumentAiOcrProperties properties,
            Function<ProcessRequest, ProcessResponse> processDocument
    ) {
        this.properties = properties;
        this.processDocument = processDocument;
        this.layoutTextRenderer = new GoogleDocumentAiLayoutTextRenderer();
    }

    @Override
    public ExtractedDocument extract(OcrRequest request) {
        ProcessResponse response;
        try {
            response = processDocument.apply(processRequest(request));
        } catch (ApiException exception) {
            throw new DocumentExtractionException("Google Document AI OCR request failed.", exception);
        } catch (RuntimeException exception) {
            throw new DocumentExtractionException("Google Document AI OCR failed.", exception);
        }

        Document document = response == null ? null : response.getDocument();
        if (document == null || document.getText().isBlank()) {
            throw new DocumentExtractionException("Google Document AI OCR did not return usable text.");
        }

        List<ExtractedPage> pages = layoutTextRenderer.pages(document);
        String renderedText = layoutTextRenderer.fullText(pages);
        if (renderedText.isBlank()) {
            throw new DocumentExtractionException("Google Document AI OCR did not return usable text.");
        }
        return new ExtractedDocument(
                renderedText,
                pages,
                ExtractionSource.OCR,
                PROVIDER_NAME,
                properties.processorVersion());
    }

    private ProcessRequest processRequest(OcrRequest request) {
        return ProcessRequest.newBuilder()
                .setName(properties.processorVersionName())
                .setRawDocument(RawDocument.newBuilder()
                        .setContent(ByteString.copyFrom(request.content()))
                        .setMimeType(normalizedMimeType(request.contentType()))
                        .build())
                .setImagelessMode(true)
                .build();
    }

    private String normalizedMimeType(String contentType) {
        String normalized = contentType == null ? "" : contentType.toLowerCase(Locale.ROOT).trim();
        if ("image/jpg".equals(normalized)) {
            return "image/jpeg";
        }
        return normalized;
    }

}
