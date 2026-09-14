package com.repocare.backend.report.extraction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.google.api.gax.rpc.UnavailableException;
import com.google.api.gax.rpc.StatusCode;
import com.google.cloud.documentai.v1.Document;
import com.google.cloud.documentai.v1.BoundingPoly;
import com.google.cloud.documentai.v1.ProcessRequest;
import com.google.cloud.documentai.v1.ProcessResponse;
import com.repocare.backend.report.GoogleDocumentAiOcrProperties;
import java.util.concurrent.atomic.AtomicReference;
import java.util.List;
import org.junit.jupiter.api.Test;

class GoogleDocumentAiOcrProviderTests {

    private static final GoogleDocumentAiOcrProperties PROPERTIES = new GoogleDocumentAiOcrProperties(
            true,
            "repocare-dev",
            "eu",
            "c67336aa0d48cff5",
            "pretrained-ocr-v2.1-2024-08-07");

    @Test
    void buildsPinnedProcessorVersionRequestWithOriginalBytesMimeTypeAndImagelessMode() {
        AtomicReference<ProcessRequest> request = new AtomicReference<>();
        GoogleDocumentAiOcrProvider provider = new GoogleDocumentAiOcrProvider(PROPERTIES, captured -> {
            request.set(captured);
            return response(document("CBC\nHGB 14.2", page(0, 12)));
        });

        ExtractedDocument extracted = provider.extract(new OcrRequest(
                "original-bytes".getBytes(),
                "application/pdf",
                "scan.pdf"));

        assertThat(request.get().getName()).isEqualTo(
                "projects/repocare-dev/locations/eu/processors/c67336aa0d48cff5/processorVersions/pretrained-ocr-v2.1-2024-08-07");
        assertThat(request.get().getRawDocument().getContent().toByteArray()).containsExactly("original-bytes".getBytes());
        assertThat(request.get().getRawDocument().getMimeType()).isEqualTo("application/pdf");
        assertThat(request.get().getImagelessMode()).isTrue();
        assertThat(extracted.source()).isEqualTo(ExtractionSource.OCR);
        assertThat(extracted.providerName()).isEqualTo("Google Document AI");
        assertThat(extracted.providerVersion()).isEqualTo("pretrained-ocr-v2.1-2024-08-07");
    }

    @Test
    void normalizesImageJpgMimeTypeForDocumentAi() {
        AtomicReference<ProcessRequest> request = new AtomicReference<>();
        GoogleDocumentAiOcrProvider provider = new GoogleDocumentAiOcrProvider(PROPERTIES, captured -> {
            request.set(captured);
            return response(document("text", page(0, 4)));
        });

        provider.extract(new OcrRequest("image".getBytes(), "image/jpg", "image.jpg"));

        assertThat(request.get().getRawDocument().getMimeType()).isEqualTo("image/jpeg");
    }

    @Test
    void reconstructsColumnWiseOcrTableIntoVisualRows() {
        String text = """
                HEMOGLOBIN
                TOTAL LEUKOCYTE COUNT
                15
                5,100
                g/dl
                13-17
                cumm
                4,800 - 10,800
                """;
        Document document = document(
                text,
                page(
                        line(text, "HEMOGLOBIN", 0.10, 0.10, 0.34, 0.13),
                        line(text, "TOTAL LEUKOCYTE COUNT", 0.10, 0.16, 0.34, 0.19),
                        line(text, "15", 0.45, 0.10, 0.50, 0.13),
                        line(text, "5,100", 0.45, 0.16, 0.52, 0.19),
                        line(text, "g/dl", 0.58, 0.10, 0.64, 0.13),
                        line(text, "13-17", 0.75, 0.10, 0.84, 0.13),
                        line(text, "cumm", 0.58, 0.16, 0.66, 0.19),
                        line(text, "4,800 - 10,800", 0.75, 0.16, 0.92, 0.19)));

        ExtractedDocument extracted = providerReturning(document).extract(new OcrRequest("png".getBytes(), "image/png", "cbc.png"));

        assertThat(extracted.pages()).extracting(ExtractedPage::text)
                .containsExactly("""
                        HEMOGLOBIN 15 g/dl 13-17
                        TOTAL LEUKOCYTE COUNT 5,100 cumm 4,800 - 10,800""");
        assertThat(extracted.text()).isEqualTo(extracted.pages().get(0).text());
    }

    @Test
    void sameRowFragmentsRenderLeftToRightRegardlessOfAnchorOrder() {
        String text = "15\nHEMOGLOBIN\ng/dl";
        Document document = document(
                text,
                page(
                        line(text, "15", 0.45, 0.10, 0.50, 0.13),
                        line(text, "g/dl", 0.58, 0.10, 0.64, 0.13),
                        line(text, "HEMOGLOBIN", 0.10, 0.10, 0.34, 0.13)));

        ExtractedDocument extracted = providerReturning(document).extract(new OcrRequest("png".getBytes(), "image/png", "cbc.png"));

        assertThat(extracted.text()).isEqualTo("HEMOGLOBIN 15 g/dl");
    }

    @Test
    void visualRowsRenderTopToBottomRegardlessOfAnchorOrder() {
        String text = "TOTAL RBC COUNT\nHEMOGLOBIN\n5\n15";
        Document document = document(
                text,
                page(
                        line(text, "TOTAL RBC COUNT", 0.10, 0.20, 0.34, 0.23),
                        line(text, "5", 0.45, 0.20, 0.50, 0.23),
                        line(text, "HEMOGLOBIN", 0.10, 0.10, 0.34, 0.13),
                        line(text, "15", 0.45, 0.10, 0.50, 0.13)));

        ExtractedDocument extracted = providerReturning(document).extract(new OcrRequest("png".getBytes(), "image/png", "cbc.png"));

        assertThat(extracted.text()).isEqualTo("""
                HEMOGLOBIN 15
                TOTAL RBC COUNT 5""");
    }

    @Test
    void slightVerticalMisalignmentClustersIntoSameVisualRow() {
        String text = "LYMPHOCYTE\nL\n18\n%\n20-40";
        Document document = document(
                text,
                page(
                        line(text, "LYMPHOCYTE", 0.10, 0.100, 0.30, 0.130),
                        line(text, "L", 0.38, 0.105, 0.40, 0.135),
                        line(text, "18", 0.45, 0.095, 0.50, 0.125),
                        line(text, "%", 0.58, 0.103, 0.60, 0.133),
                        line(text, "20-40", 0.75, 0.097, 0.84, 0.127)));

        ExtractedDocument extracted = providerReturning(document).extract(new OcrRequest("png".getBytes(), "image/png", "cbc.png"));

        assertThat(extracted.text()).isEqualTo("LYMPHOCYTE L 18 % 20-40");
    }

    @Test
    void absolutePixelVerticesNormalizeUsingPageDimensions() {
        String text = "PLATELET COUNT\n3.5";
        Document document = document(
                text,
                Document.Page.newBuilder()
                        .setDimension(Document.Page.Dimension.newBuilder().setWidth(1000).setHeight(1000))
                        .addLines(lineWithPixelBox(text, "PLATELET COUNT", 100, 100, 300, 130))
                        .addLines(lineWithPixelBox(text, "3.5", 450, 100, 500, 130))
                        .build());

        ExtractedDocument extracted = providerReturning(document).extract(new OcrRequest("png".getBytes(), "image/png", "cbc.png"));

        assertThat(extracted.text()).isEqualTo("PLATELET COUNT 3.5");
    }

    @Test
    void nearbySeparateVisualRowsRemainSeparate() {
        String text = "NEUTROPHILS\n79\nLYMPHOCYTE\n18";
        Document document = document(
                text,
                page(
                        line(text, "NEUTROPHILS", 0.10, 0.100, 0.30, 0.125),
                        line(text, "79", 0.45, 0.100, 0.50, 0.125),
                        line(text, "LYMPHOCYTE", 0.10, 0.140, 0.30, 0.165),
                        line(text, "18", 0.45, 0.140, 0.50, 0.165)));

        ExtractedDocument extracted = providerReturning(document).extract(new OcrRequest("png".getBytes(), "image/png", "cbc.png"));

        assertThat(extracted.text()).isEqualTo("""
                NEUTROPHILS 79
                LYMPHOCYTE 18""");
    }

    @Test
    void multiPageTextUsesRenderedPagesInPageNumberOrder() {
        String text = "HGB\n14\nALT\n31";
        Document document = document(
                text,
                page(line(text, "HGB", 0.10, 0.10, 0.20, 0.13), line(text, "14", 0.45, 0.10, 0.50, 0.13)),
                page(line(text, "ALT", 0.10, 0.10, 0.20, 0.13), line(text, "31", 0.45, 0.10, 0.50, 0.13)));

        ExtractedDocument extracted = providerReturning(document).extract(new OcrRequest("pdf".getBytes(), "application/pdf", "scan.pdf"));

        assertThat(extracted.pages()).extracting(ExtractedPage::pageNumber).containsExactly(1, 2);
        assertThat(extracted.pages()).extracting(ExtractedPage::text).containsExactly("HGB 14", "ALT 31");
        assertThat(extracted.text()).isEqualTo("HGB 14\nALT 31");
    }

    @Test
    void mapsPagesInOrderWithMultiSegmentAnchorsWhenLineGeometryIsAbsent() {
        Document document = document(
                "Page one\nnoise\nPage two",
                page(segment(0, 9)),
                page(segment(15, 19), segment(19, 23)));
        GoogleDocumentAiOcrProvider provider = providerReturning(document);

        ExtractedDocument extracted = provider.extract(new OcrRequest("pdf".getBytes(), "application/pdf", "scan.pdf"));

        assertThat(extracted.text()).isEqualTo("Page one\n\nPage two");
        assertThat(extracted.pages()).extracting(ExtractedPage::pageNumber).containsExactly(1, 2);
        assertThat(extracted.pages()).extracting(ExtractedPage::text).containsExactly("Page one\n", "Page two");
    }

    @Test
    void missingAndMalformedAnchorsMapToBoundedPageTextWithoutInventingText() {
        Document document = document(
                "abcdef",
                Document.Page.newBuilder().build(),
                page(segment(-5, 3)),
                page(segment(3, 99)),
                page(segment(4, 2)));
        GoogleDocumentAiOcrProvider provider = providerReturning(document);

        ExtractedDocument extracted = provider.extract(new OcrRequest("png".getBytes(), "image/png", "scan.png"));

        assertThat(extracted.pages()).extracting(ExtractedPage::text)
                .containsExactly("", "abc", "def", "");
    }

    @Test
    void blankOcrOutputFailsThroughExtractionException() {
        GoogleDocumentAiOcrProvider provider = providerReturning(document("   ", page(0, 3)));

        assertThatThrownBy(() -> provider.extract(new OcrRequest("pdf".getBytes(), "application/pdf", "scan.pdf")))
                .isInstanceOf(DocumentExtractionException.class)
                .hasMessageContaining("did not return usable text");
    }

    @Test
    void sdkFailureMapsToGenericExtractionExceptionWithoutConfigurationLeak() {
        GoogleDocumentAiOcrProvider provider = new GoogleDocumentAiOcrProvider(PROPERTIES, request -> {
            throw new UnavailableException(
                    "provider unavailable",
                    new RuntimeException("transport failed"),
                    unavailableStatusCode(),
                    false);
        });

        assertThatThrownBy(() -> provider.extract(new OcrRequest("pdf".getBytes(), "application/pdf", "scan.pdf")))
                .isInstanceOf(DocumentExtractionException.class)
                .hasMessageContaining("Google Document AI OCR request failed")
                .hasMessageNotContaining("repocare-dev")
                .hasMessageNotContaining("c67336aa0d48cff5")
                .hasMessageNotContaining("pretrained-ocr");
    }

    @Test
    void capturesRealTokensAlongsideLineEvidenceWithStableIdsAndProviderConfidence() {
        String text = "Alpha 14\nBeta Negative";
        Document.Page page = page(
                line(text, "Alpha 14", 0.1, 0.1, 0.9, 0.13),
                line(text, "Beta Negative", 0.1, 0.2, 0.9, 0.23)).toBuilder()
                .addTokens(token(text, "Alpha", 0.1, 0.1, 0.3, 0.13, 0.98f))
                .addTokens(token(text, "14", 0.7, 0.1, 0.8, 0.13, 0.95f))
                .addTokens(token(text, "Beta", 0.1, 0.2, 0.3, 0.23, null))
                .addTokens(token(text, "Negative", 0.7, 0.2, 0.9, 0.23, null)).build();
        GoogleDocumentAiOcrProvider provider = providerReturning(document(text, page));
        OcrRequest request = new OcrRequest("png".getBytes(), "image/png", "test.png");
        ExtractedDocument extracted = provider.extract(request);
        assertThat(extracted).isEqualTo(provider.extract(request));
        assertThat(extracted.text()).isEqualTo(text);
        assertThat(extracted.pages().get(0).text()).isEqualTo(text);
        List<PositionedText> elements = extracted.pages().get(0).layout().elements();
        assertThat(elements).extracting(PositionedText::id)
                .containsExactly("token-1", "token-2", "token-3", "token-4", "line-1", "line-2");
        assertThat(elements.subList(0, 4)).allSatisfy(element ->
                assertThat(element.granularity()).isEqualTo(TextGranularity.TOKEN));
        assertThat(elements.get(0).confidence()).isEqualTo((double) 0.98f);
        assertThat(elements.get(1).boundingBox().left()).isGreaterThan(elements.get(0).boundingBox().right());
        assertThat(elements.get(0).sourceGroupId()).isEqualTo("line-1");
        assertThat(elements.get(3).sourceGroupId()).isEqualTo("line-2");
        assertThat(elements.get(2).confidence()).isNull();
        assertThat(elements.get(4).confidence()).isNull();
        assertThat(elements.get(4).granularity()).isEqualTo(TextGranularity.LINE);
    }

    @Test
    void geometryPreservesDecodedWhitespaceAndBilingualTextVerbatim() {
        String text = "  English \u0627\u0644\u062f\u0645\n";
        Document.Page page = page(line(text, text, 0.1, 0.1, 0.8, 0.2));
        ExtractedDocument extracted = providerReturning(document(text, page))
                .extract(new OcrRequest("png".getBytes(), "image/png", "test.png"));
        assertThat(extracted.text()).isEqualTo(text.trim());
        assertThat(extracted.pages().get(0).layout().elements().get(0).text()).isEqualTo(text);
    }

    @Test
    void pixelAndNormalizedBoxesShareCoordinatesAndLineConfidenceIsRetained() {
        String text = "Alpha";
        Document.Page normalized = page(line(text, text, 0.1, 0.2, 0.8, 0.3));
        Document.Page pixels = Document.Page.newBuilder()
                .setDimension(Document.Page.Dimension.newBuilder().setWidth(1000).setHeight(2000))
                .addLines(lineWithPixelBox(text, text, 100, 400, 800, 600).toBuilder()
                        .setLayout(lineWithPixelBox(text, text, 100, 400, 800, 600).getLayout().toBuilder().setConfidence(0.9f)))
                .build();
        ExtractedDocument extracted = providerReturning(document(text, normalized, pixels))
                .extract(new OcrRequest("pdf".getBytes(), "application/pdf", "test.pdf"));
        assertThat(extracted.text()).isEqualTo("Alpha\nAlpha");
        BoundingBox a = extracted.pages().get(0).layout().elements().get(0).boundingBox();
        PositionedText pixelLine = extracted.pages().get(1).layout().elements().get(0);
        assertThat(pixelLine.boundingBox().left()).isCloseTo(a.left(), within(0.000001));
        assertThat(pixelLine.boundingBox().top()).isCloseTo(a.top(), within(0.000001));
        assertThat(pixelLine.boundingBox().right()).isCloseTo(a.right(), within(0.000001));
        assertThat(pixelLine.boundingBox().bottom()).isCloseTo(a.bottom(), within(0.000001));
        assertThat(pixelLine.confidence()).isEqualTo((double) 0.9f);
    }

    @Test
    void pageOrientationTransformsAllEvidenceWithoutChangingRenderedText() {
        String text = "Alpha";
        for (Document.Page.Layout.Orientation orientation : List.of(
                Document.Page.Layout.Orientation.PAGE_UP, Document.Page.Layout.Orientation.PAGE_RIGHT,
                Document.Page.Layout.Orientation.PAGE_DOWN, Document.Page.Layout.Orientation.PAGE_LEFT)) {
            Document.Page page = page(line(text, text, 0.1, 0.2, 0.3, 0.4)).toBuilder()
                    .setLayout(Document.Page.Layout.newBuilder().setOrientation(orientation))
                    .addTokens(token(text, text, 0.1, 0.2, 0.3, 0.4, null)).build();
            ExtractedDocument extracted = providerReturning(document(text, page))
                    .extract(new OcrRequest("png".getBytes(), "image/png", "test.png"));
            assertThat(extracted.text()).isEqualTo(text);
            BoundingBox expected = switch (orientation) {
                case PAGE_RIGHT -> new BoundingBox(0.2, 0.7, 0.4, 0.9);
                case PAGE_DOWN -> new BoundingBox(0.7, 0.6, 0.9, 0.8);
                case PAGE_LEFT -> new BoundingBox(0.6, 0.1, 0.8, 0.3);
                default -> new BoundingBox(0.1, 0.2, 0.3, 0.4);
            };
            assertThat(extracted.pages().get(0).layout().elements()).allSatisfy(element -> {
                assertThat(element.boundingBox().left()).isCloseTo(expected.left(), within(0.000001));
                assertThat(element.boundingBox().top()).isCloseTo(expected.top(), within(0.000001));
                assertThat(element.boundingBox().right()).isCloseTo(expected.right(), within(0.000001));
                assertThat(element.boundingBox().bottom()).isCloseTo(expected.bottom(), within(0.000001));
            });
        }
    }

    @Test
    void partialTokenGeometryRetainsValidTokensAndCompleteLineEvidence() {
        String text = "Alpha 14";
        Document.Page page = page(line(text, text, 0.1, 0.1, 0.9, 0.2)).toBuilder()
                .addTokens(token(text, "Alpha", 0.1, 0.1, 0.3, 0.2, null))
                .addTokens(Document.Page.Token.newBuilder().setLayout(Document.Page.Layout.newBuilder()
                        .setTextAnchor(Document.TextAnchor.newBuilder().addTextSegments(segment(6, 8)))))
                .build();
        ExtractedDocument extracted = providerReturning(document(text, page))
                .extract(new OcrRequest("png".getBytes(), "image/png", "test.png"));
        assertThat(extracted.text()).isEqualTo(text);
        assertThat(extracted.pages().get(0).layout().elements()).extracting(PositionedText::text)
                .containsExactly("Alpha", "Alpha 14");
        assertThat(extracted.pages().get(0).layout().elements()).extracting(PositionedText::id)
                .containsExactly("token-1", "line-1");
    }

    @Test
    void missingOrInvalidGeometryKeepsPageAnchorTextAndValidNeighborTokens() {
        String text = "Alpha Beta";
        Document.Page page = page(0, text.length()).toBuilder()
                .addTokens(token(text, "Alpha", Double.NaN, 0.1, 0.3, 0.2, null))
                .addTokens(token(text, "Beta", 0.6, 0.1, 0.8, 0.2, null)).build();
        ExtractedDocument partial = providerReturning(document(text, page))
                .extract(new OcrRequest("png".getBytes(), "image/png", "test.png"));
        assertThat(partial.text()).isEqualTo(text);
        assertThat(partial.pages().get(0).layout().elements()).extracting(PositionedText::id).containsExactly("token-2");
        ExtractedDocument missing = providerReturning(document(text, page(0, text.length())))
                .extract(new OcrRequest("png".getBytes(), "image/png", "test.png"));
        assertThat(missing.text()).isEqualTo(text);
        assertThat(missing.pages().get(0).layout()).isNull();
    }

    @Test
    void invalidDimensionsAnchorsAndConfidenceDoNotFabricateEvidence() {
        String text = "Alpha";
        Document.Page page = page(0, text.length()).toBuilder()
                .setDimension(Document.Page.Dimension.newBuilder().setWidth(0).setHeight(1000))
                .addTokens(Document.Page.Token.newBuilder().setLayout(lineWithPixelBox(text, text, 10, 20, 30, 40).getLayout()))
                .addTokens(token(text, text, 0.1, 0.1, 0.3, 0.2, null).toBuilder()
                        .setLayout(Document.Page.Layout.newBuilder().setBoundingPoly(normalizedBox(0.1, 0.1, 0.3, 0.2))
                                .setTextAnchor(Document.TextAnchor.newBuilder().addTextSegments(segment(-1, 99)))))
                .addTokens(token(text, text, 0.1, 0.1, 0.3, 0.2, 0f))
                .addTokens(token(text, text, 0.1, 0.1, 0.3, 0.2, Float.NaN)).build();
        ExtractedDocument extracted = providerReturning(document(text, page))
                .extract(new OcrRequest("png".getBytes(), "image/png", "test.png"));
        assertThat(extracted.text()).isEqualTo(text);
        assertThat(extracted.pages().get(0).layout().elements()).extracting(PositionedText::id)
                .containsExactly("token-3", "token-4");
        assertThat(extracted.pages().get(0).layout().elements()).allSatisfy(element -> assertThat(element.confidence()).isNull());
    }

    private Document.Page.Token token(String fullText, String text, double left, double top, double right, double bottom, Float confidence) {
        Document.Page.Layout.Builder layout = line(fullText, text, left, top, right, bottom).getLayout().toBuilder();
        if (confidence != null) {
            layout.setConfidence(confidence);
        }
        return Document.Page.Token.newBuilder().setLayout(layout).build();
    }

    private GoogleDocumentAiOcrProvider providerReturning(Document document) {
        return new GoogleDocumentAiOcrProvider(PROPERTIES, request -> response(document));
    }

    private ProcessResponse response(Document document) {
        return ProcessResponse.newBuilder()
                .setDocument(document)
                .build();
    }

    private Document document(String text, Document.Page... pages) {
        return Document.newBuilder()
                .setText(text)
                .addAllPages(java.util.List.of(pages))
                .build();
    }

    private Document.Page page(long start, long end) {
        return page(segment(start, end));
    }

    private Document.Page page(Document.TextAnchor.TextSegment... segments) {
        return Document.Page.newBuilder()
                .setLayout(Document.Page.Layout.newBuilder()
                        .setTextAnchor(Document.TextAnchor.newBuilder()
                                .addAllTextSegments(java.util.List.of(segments))))
                .build();
    }

    private Document.Page page(Document.Page.Line... lines) {
        return Document.Page.newBuilder()
                .addAllLines(java.util.List.of(lines))
                .build();
    }

    private Document.Page.Line line(String documentText, String text, double minX, double minY, double maxX, double maxY) {
        int start = documentText.indexOf(text);
        assertThat(start).as("test text anchor for " + text).isGreaterThanOrEqualTo(0);
        return Document.Page.Line.newBuilder()
                .setLayout(Document.Page.Layout.newBuilder()
                        .setTextAnchor(Document.TextAnchor.newBuilder()
                                .addTextSegments(segment(start, start + text.length())))
                        .setBoundingPoly(normalizedBox(minX, minY, maxX, maxY)))
                .build();
    }

    private Document.Page.Line lineWithPixelBox(String documentText, String text, int minX, int minY, int maxX, int maxY) {
        int start = documentText.indexOf(text);
        assertThat(start).as("test text anchor for " + text).isGreaterThanOrEqualTo(0);
        return Document.Page.Line.newBuilder()
                .setLayout(Document.Page.Layout.newBuilder()
                        .setTextAnchor(Document.TextAnchor.newBuilder()
                                .addTextSegments(segment(start, start + text.length())))
                        .setBoundingPoly(pixelBox(minX, minY, maxX, maxY)))
                .build();
    }

    private BoundingPoly normalizedBox(double minX, double minY, double maxX, double maxY) {
        return BoundingPoly.newBuilder()
                .addNormalizedVertices(normalizedVertex(minX, minY))
                .addNormalizedVertices(normalizedVertex(maxX, minY))
                .addNormalizedVertices(normalizedVertex(maxX, maxY))
                .addNormalizedVertices(normalizedVertex(minX, maxY))
                .build();
    }

    private com.google.cloud.documentai.v1.NormalizedVertex normalizedVertex(double x, double y) {
        return com.google.cloud.documentai.v1.NormalizedVertex.newBuilder()
                .setX((float) x)
                .setY((float) y)
                .build();
    }

    private BoundingPoly pixelBox(int minX, int minY, int maxX, int maxY) {
        return BoundingPoly.newBuilder()
                .addVertices(vertex(minX, minY))
                .addVertices(vertex(maxX, minY))
                .addVertices(vertex(maxX, maxY))
                .addVertices(vertex(minX, maxY))
                .build();
    }

    private com.google.cloud.documentai.v1.Vertex vertex(int x, int y) {
        return com.google.cloud.documentai.v1.Vertex.newBuilder()
                .setX(x)
                .setY(y)
                .build();
    }

    private Document.TextAnchor.TextSegment segment(long start, long end) {
        return Document.TextAnchor.TextSegment.newBuilder()
                .setStartIndex(start)
                .setEndIndex(end)
                .build();
    }

    private StatusCode unavailableStatusCode() {
        return new StatusCode() {
            @Override
            public Code getCode() {
                return Code.UNAVAILABLE;
            }

            @Override
            public Object getTransportCode() {
                return "UNAVAILABLE";
            }
        };
    }
}
