package com.repocare.backend.report.extraction;

import com.google.cloud.documentai.v1.BoundingPoly;
import com.google.cloud.documentai.v1.Document;
import java.util.ArrayList;
import java.util.List;

/** Source tokens and lines only; no row association or semantic ordering. */
final class GoogleDocumentAiPageLayoutCapture {
    PageLayout capture(String documentText, Document.Page page) {
        List<PositionedText> elements = new ArrayList<>();
        for (int i = 0; i < page.getTokensCount(); i++) {
            Document.Page.Token token = page.getTokens(i);
            if (token.hasLayout()) {
                add(elements, "token-" + (i + 1), documentText, token.getLayout(), page,
                        TextGranularity.TOKEN, sourceLine(token.getLayout(), page));
            }
        }
        // Keep real line evidence too, including lines with only partial token coverage.
        // Consumers must treat grouped line/token evidence as alternative granularities.
        for (int i = 0; i < page.getLinesCount(); i++) {
            Document.Page.Line line = page.getLines(i);
            if (line.hasLayout()) {
                add(elements, "line-" + (i + 1), documentText, line.getLayout(), page,
                        TextGranularity.LINE, null);
            }
        }
        return elements.isEmpty() ? null : new PageLayout(elements);
    }

    private void add(List<PositionedText> elements, String id, String documentText,
            Document.Page.Layout layout, Document.Page page, TextGranularity granularity, String group) {
        String text = anchoredText(documentText, layout);
        BoundingBox box = bounds(layout, page);
        if (text == null || text.isEmpty() || box == null) {
            return;
        }
        // This proto3 scalar has no presence bit: absent and explicit zero are indistinguishable.
        float confidence = layout.getConfidence();
        Double knownConfidence = Float.isFinite(confidence) && confidence > 0 && confidence <= 1
                ? (double) confidence : null;
        elements.add(new PositionedText(id, text, box, granularity, knownConfidence, group));
    }

    private String anchoredText(String text, Document.Page.Layout layout) {
        if (!layout.hasTextAnchor() || layout.getTextAnchor().getTextSegmentsCount() == 0) {
            return null;
        }
        StringBuilder decoded = new StringBuilder();
        for (Document.TextAnchor.TextSegment segment : layout.getTextAnchor().getTextSegmentsList()) {
            long start = segment.getStartIndex();
            long end = segment.getEndIndex();
            if (start < 0 || end <= start || end > text.length()) {
                return null;
            }
            decoded.append(text, (int) start, (int) end);
        }
        return decoded.toString();
    }

    private String sourceLine(Document.Page.Layout token, Document.Page page) {
        if (!token.hasTextAnchor() || token.getTextAnchor().getTextSegmentsCount() == 0) {
            return null;
        }
        String match = null;
        for (int i = 0; i < page.getLinesCount(); i++) {
            Document.Page.Layout line = page.getLines(i).getLayout();
            if (line.hasTextAnchor() && token.getTextAnchor().getTextSegmentsList().stream().allMatch(part ->
                    part.getEndIndex() > part.getStartIndex()
                            && line.getTextAnchor().getTextSegmentsList().stream().anyMatch(span ->
                            span.getStartIndex() <= part.getStartIndex() && span.getEndIndex() >= part.getEndIndex()))) {
                if (match != null) {
                    return null; // Do not guess between overlapping provider anchors.
                }
                match = "line-" + (i + 1);
            }
        }
        return match;
    }

    private BoundingBox bounds(Document.Page.Layout layout, Document.Page page) {
        if (!layout.hasBoundingPoly()) {
            return null;
        }
        BoundingPoly polygon = layout.getBoundingPoly();
        List<double[]> points = new ArrayList<>();
        if (polygon.getNormalizedVerticesCount() >= 3) {
            polygon.getNormalizedVerticesList().forEach(vertex -> points.add(new double[] {vertex.getX(), vertex.getY()}));
        } else if (polygon.getVerticesCount() >= 3 && page.hasDimension()) {
            double width = page.getDimension().getWidth();
            double height = page.getDimension().getHeight();
            if (!Double.isFinite(width) || !Double.isFinite(height) || width <= 0 || height <= 0) {
                return null;
            }
            polygon.getVerticesList().forEach(vertex -> points.add(new double[] {vertex.getX() / width, vertex.getY() / height}));
        } else {
            return null;
        }
        double left = Double.POSITIVE_INFINITY;
        double top = Double.POSITIVE_INFINITY;
        double right = Double.NEGATIVE_INFINITY;
        double bottom = Double.NEGATIVE_INFINITY;
        // A single page transform keeps all elements in the same frame. Never rotate each token independently.
        Document.Page.Layout.Orientation orientation = page.getLayout().getOrientation();
        for (double[] point : points) {
            double x = point[0];
            double y = point[1];
            double nx;
            double ny;
            switch (orientation) {
                case PAGE_RIGHT -> { nx = y; ny = 1 - x; }
                case PAGE_DOWN -> { nx = 1 - x; ny = 1 - y; }
                case PAGE_LEFT -> { nx = 1 - y; ny = x; }
                case PAGE_UP, ORIENTATION_UNSPECIFIED -> { nx = x; ny = y; }
                default -> { return null; }
            }
            if (!Double.isFinite(nx) || !Double.isFinite(ny)) {
                return null;
            }
            left = Math.min(left, nx);
            top = Math.min(top, ny);
            right = Math.max(right, nx);
            bottom = Math.max(bottom, ny);
        }
        return right > left && bottom > top ? new BoundingBox(left, top, right, bottom) : null;
    }
}
