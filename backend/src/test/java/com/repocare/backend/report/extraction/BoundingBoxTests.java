package com.repocare.backend.report.extraction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class BoundingBoxTests {
    @Test
    void preservesValidCoordinates() {
        BoundingBox box = new BoundingBox(0.1, 0.2, 0.8, 0.9);

        assertThat(box.left()).isEqualTo(0.1);
        assertThat(box.top()).isEqualTo(0.2);
        assertThat(box.right()).isEqualTo(0.8);
        assertThat(box.bottom()).isEqualTo(0.9);
    }

    @Test
    void allowsZeroAreaAndCoordinatesOutsideUnitIntervalWithoutClamping() {
        assertThat(new BoundingBox(-0.1, 0.5, 1.1, 0.5))
                .isEqualTo(new BoundingBox(-0.1, 0.5, 1.1, 0.5));
        assertThat(new BoundingBox(0.2, 0.2, 0.2, 0.2).left()).isEqualTo(0.2);
    }

    @Test
    void rejectsEveryNonFiniteCoordinate() {
        for (double value : new double[] {Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) {
            assertThatThrownBy(() -> new BoundingBox(value, 0, 1, 1)).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> new BoundingBox(0, value, 1, 1)).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> new BoundingBox(0, 0, value, 1)).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> new BoundingBox(0, 0, 1, value)).isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void rejectsInvertedAxes() {
        assertThatThrownBy(() -> new BoundingBox(0.8, 0, 0.2, 1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new BoundingBox(0, 0.8, 1, 0.2)).isInstanceOf(IllegalArgumentException.class);
    }
}
