package com.repocare.backend.report.extraction;

/**
 * Bounds in an upright page coordinate system with a top-left origin.
 * Intended for normalized page-relative coordinates; values are not clamped to [0, 1].
 */
public record BoundingBox(double left, double top, double right, double bottom) {
    public BoundingBox {
        if (!Double.isFinite(left) || !Double.isFinite(top)
                || !Double.isFinite(right) || !Double.isFinite(bottom)) {
            throw new IllegalArgumentException("Bounding box coordinates must be finite.");
        }
        if (left > right || top > bottom) {
            throw new IllegalArgumentException("Bounding box coordinates must not be inverted.");
        }
    }
}
