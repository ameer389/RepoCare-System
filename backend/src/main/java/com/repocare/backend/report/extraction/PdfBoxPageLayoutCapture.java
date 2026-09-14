package com.repocare.backend.report.extraction;

import java.util.ArrayList;
import java.util.List;
import org.apache.pdfbox.text.TextPosition;
import org.apache.pdfbox.util.Matrix;

/** Captures original glyph/run evidence before the text renderer clusters or merges it. */
final class PdfBoxPageLayoutCapture {
    private final List<PositionedText> elements = new ArrayList<>();
    private int positionIndex;

    void accept(TextPosition position) {
        String id = "glyph-" + ++positionIndex;
        if (position == null || position.getUnicode() == null || position.getUnicode().isEmpty()) {
            return;
        }
        BoundingBox box = bounds(position);
        if (box != null) {
            // A TextPosition may decode to several characters (e.g. a ligature), not a word.
            elements.add(new PositionedText(id, position.getUnicode(), box,
                    TextGranularity.FRAGMENT, null, null));
        }
    }

    PageLayout layout() {
        return elements.isEmpty() ? null : new PageLayout(elements);
    }

    private BoundingBox bounds(TextPosition position) {
        double width = position.getPageWidth();
        double height = position.getPageHeight();
        int rotation = position.getRotation();
        if (!positiveFinite(width) || !positiveFinite(height)
                || (rotation != 0 && rotation != 90 && rotation != 180 && rotation != 270)) {
            return null;
        }
        // PDFBox has already subtracted the crop-box origin from the matrix and endpoints.
        Matrix matrix = position.getTextMatrix();
        double glyphHeight = Math.max(position.getHeightDir(), position.getFontSizeInPt());
        double verticalScale = Math.hypot(matrix.getShearX(), matrix.getScaleY());
        if (!positiveFinite(glyphHeight) || !positiveFinite(verticalScale)) {
            return null;
        }
        double upX = matrix.getShearX() / verticalScale * glyphHeight;
        double upY = matrix.getScaleY() / verticalScale * glyphHeight;
        double x = matrix.getTranslateX();
        double y = matrix.getTranslateY();
        double endX = position.getEndX();
        double endY = position.getEndY();
        double[][] corners = {{x, y}, {endX, endY}, {x + upX, y + upY}, {endX + upX, endY + upY}};
        double left = Double.POSITIVE_INFINITY;
        double top = Double.POSITIVE_INFINITY;
        double right = Double.NEGATIVE_INFINITY;
        double bottom = Double.NEGATIVE_INFINITY;
        for (double[] corner : corners) {
            double u = corner[0] / width;
            double v = corner[1] / height;
            double nx;
            double ny;
            switch (rotation) {
                case 90 -> { nx = v; ny = u; }
                case 180 -> { nx = 1 - u; ny = v; }
                case 270 -> { nx = 1 - v; ny = 1 - u; }
                default -> { nx = u; ny = 1 - v; }
            }
            if (!Double.isFinite(nx) || !Double.isFinite(ny)) {
                return null;
            }
            left = Math.min(left, nx);
            top = Math.min(top, ny);
            right = Math.max(right, nx);
            bottom = Math.max(bottom, ny);
        }
        return new BoundingBox(left, top, right, bottom);
    }

    private boolean positiveFinite(double value) {
        return Double.isFinite(value) && value > 0;
    }
}
