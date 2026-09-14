package com.repocare.backend.report.extraction;

import com.google.cloud.documentai.v1.BoundingPoly;
import com.google.cloud.documentai.v1.Document;
import com.google.cloud.documentai.v1.Vertex;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

final class GoogleDocumentAiLayoutTextRenderer {

    List<ExtractedPage> pages(Document document) {
        List<ExtractedPage> pages = new ArrayList<>();
        String documentText = document.getText();
        for (int index = 0; index < document.getPagesCount(); index++) {
            Document.Page page = document.getPages(index);
            String text = renderPage(documentText, page);
            pages.add(new ExtractedPage(index + 1, text,
                    new GoogleDocumentAiPageLayoutCapture().capture(documentText, page)));
        }
        return List.copyOf(pages);
    }

    String fullText(List<ExtractedPage> pages) {
        return String.join("\n", pages.stream().map(ExtractedPage::text).toList());
    }

    private String renderPage(String documentText, Document.Page page) {
        List<LineFragment> fragments = lineFragments(documentText, page);
        if (fragments.isEmpty()) {
            return pageText(documentText, page);
        }
        String rendered = renderRows(fragments);
        if (rendered.isBlank()) {
            return pageText(documentText, page);
        }
        return rendered;
    }

    private List<LineFragment> lineFragments(String documentText, Document.Page page) {
        List<LineFragment> fragments = new ArrayList<>();
        for (Document.Page.Line line : page.getLinesList()) {
            if (!line.hasLayout() || !line.getLayout().hasTextAnchor() || !line.getLayout().hasBoundingPoly()) {
                continue;
            }
            String text = anchoredText(documentText, line.getLayout().getTextAnchor()).trim();
            if (text.isBlank()) {
                continue;
            }
            Bounds bounds = bounds(line.getLayout().getBoundingPoly(), page);
            if (bounds == null || bounds.height() <= 0) {
                continue;
            }
            fragments.add(new LineFragment(text.replaceAll("\\s+", " "), bounds));
        }
        return fragments;
    }

    private String renderRows(List<LineFragment> fragments) {
        List<VisualRow> rows = new ArrayList<>();
        fragments.stream()
                .sorted(Comparator.comparingDouble(LineFragment::centerY).thenComparingDouble(LineFragment::leftX))
                .forEach(fragment -> {
                    VisualRow row = rows.stream()
                            .filter(candidate -> candidate.sameRow(fragment))
                            .min(Comparator.comparingDouble(candidate -> Math.abs(candidate.centerY() - fragment.centerY())))
                            .orElse(null);
                    if (row == null) {
                        rows.add(new VisualRow(fragment));
                    } else {
                        row.add(fragment);
                    }
                });

        rows.sort(Comparator.comparingDouble(VisualRow::centerY));
        List<String> renderedRows = new ArrayList<>();
        for (VisualRow row : rows) {
            renderedRows.add(row.text());
        }
        return String.join("\n", renderedRows);
    }

    private Bounds bounds(BoundingPoly polygon, Document.Page page) {
        List<Point> points = points(polygon, page);
        if (points.isEmpty()) {
            return null;
        }
        double minX = points.stream().mapToDouble(Point::x).min().orElse(0);
        double maxX = points.stream().mapToDouble(Point::x).max().orElse(0);
        double minY = points.stream().mapToDouble(Point::y).min().orElse(0);
        double maxY = points.stream().mapToDouble(Point::y).max().orElse(0);
        if (maxX <= minX || maxY <= minY) {
            return null;
        }
        return new Bounds(minX, maxX, minY, maxY);
    }

    private List<Point> points(BoundingPoly polygon, Document.Page page) {
        if (polygon.getNormalizedVerticesCount() > 0) {
            return polygon.getNormalizedVerticesList().stream()
                    .map(vertex -> new Point(vertex.getX(), vertex.getY()))
                    .toList();
        }
        if (polygon.getVerticesCount() == 0 || !page.hasDimension()) {
            return List.of();
        }
        double width = page.getDimension().getWidth();
        double height = page.getDimension().getHeight();
        if (width <= 0 || height <= 0) {
            return List.of();
        }
        List<Point> points = new ArrayList<>();
        for (Vertex vertex : polygon.getVerticesList()) {
            points.add(new Point(vertex.getX() / width, vertex.getY() / height));
        }
        return points;
    }

    private String pageText(String documentText, Document.Page page) {
        if (!page.hasLayout() || !page.getLayout().hasTextAnchor()) {
            return "";
        }
        return anchoredText(documentText, page.getLayout().getTextAnchor());
    }

    private String anchoredText(String documentText, Document.TextAnchor textAnchor) {
        StringBuilder text = new StringBuilder();
        for (Document.TextAnchor.TextSegment segment : textAnchor.getTextSegmentsList()) {
            text.append(segmentText(documentText, segment));
        }
        return text.toString();
    }

    private String segmentText(String documentText, Document.TextAnchor.TextSegment segment) {
        int start = boundedIndex(segment.getStartIndex(), documentText.length());
        int end = boundedIndex(segment.getEndIndex(), documentText.length());
        if (end <= start) {
            return "";
        }
        return documentText.substring(start, end);
    }

    private int boundedIndex(long index, int length) {
        if (index < 0) {
            return 0;
        }
        if (index > length) {
            return length;
        }
        return (int) index;
    }

    private record Point(double x, double y) {
    }

    private record Bounds(double minX, double maxX, double minY, double maxY) {
        double centerY() {
            return (minY + maxY) / 2.0;
        }

        double height() {
            return maxY - minY;
        }

        double verticalOverlap(Bounds other) {
            return Math.max(0, Math.min(maxY, other.maxY) - Math.max(minY, other.minY));
        }
    }

    private record LineFragment(String text, Bounds bounds) {
        double centerY() {
            return bounds.centerY();
        }

        double leftX() {
            return bounds.minX();
        }

        double height() {
            return bounds.height();
        }
    }

    private static final class VisualRow {
        private final List<LineFragment> fragments = new ArrayList<>();

        private VisualRow(LineFragment fragment) {
            fragments.add(fragment);
        }

        private void add(LineFragment fragment) {
            fragments.add(fragment);
        }

        private boolean sameRow(LineFragment fragment) {
            double rowCenter = centerY();
            double rowHeight = height();
            double centerTolerance = Math.max(rowHeight, fragment.height()) * 0.55;
            double minHeight = Math.min(rowHeight, fragment.height());
            double overlap = bounds().verticalOverlap(fragment.bounds());
            return Math.abs(rowCenter - fragment.centerY()) <= centerTolerance
                    || (minHeight > 0 && overlap / minHeight >= 0.35);
        }

        private double centerY() {
            return bounds().centerY();
        }

        private double height() {
            return bounds().height();
        }

        private Bounds bounds() {
            double minX = fragments.stream().mapToDouble(LineFragment::leftX).min().orElse(0);
            double maxX = fragments.stream().mapToDouble(fragment -> fragment.bounds().maxX()).max().orElse(0);
            double minY = fragments.stream().mapToDouble(fragment -> fragment.bounds().minY()).min().orElse(0);
            double maxY = fragments.stream().mapToDouble(fragment -> fragment.bounds().maxY()).max().orElse(0);
            return new Bounds(minX, maxX, minY, maxY);
        }

        private String text() {
            return String.join(" ", fragments.stream()
                    .sorted(Comparator.comparingDouble(LineFragment::leftX))
                    .map(LineFragment::text)
                    .toList());
        }
    }
}
