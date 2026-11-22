package com.repocare.backend.sensor;

import com.repocare.backend.common.time.RepoCareTime;
import com.repocare.backend.firebase.document.SensorReadingDocument;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;

/**
 * Pure daily aggregation owned by Sensor Readings (shared/domain/sensor-readings.md). Trends consumes the result and
 * never cleans raw readings itself.
 *
 * <p>Rules: only {@code VALID} readings of the requested type, with a finite value and the type's normalized unit,
 * count. The day is {@code recordedAt} in Asia/Riyadh. The daily value is the arithmetic mean of that day's eligible
 * readings, rounded half-up to one decimal.
 */
final class SensorDailyAggregator {

    static final String QUALITY_VALID = "VALID";

    private SensorDailyAggregator() {
    }

    /**
     * Aggregates one reading type into daily points in ascending date order.
     *
     * @param readCapReached {@code true} when the source read hit its limit. The read keeps the newest readings, so
     *                       the oldest day may then be only partly read; that day is dropped rather than averaged
     *                       from an incomplete set.
     */
    static List<SensorDailyPoint> aggregate(String readingType, String normalizedUnit,
            List<SensorReadingDocument> readings, boolean readCapReached) {
        TreeMap<LocalDate, List<Double>> valuesByDay = new TreeMap<>();
        for (SensorReadingDocument reading : readings) {
            if (isEligible(reading, readingType, normalizedUnit)) {
                LocalDate day = LocalDate.ofInstant(reading.recordedAt(), RepoCareTime.BUSINESS_ZONE);
                valuesByDay.computeIfAbsent(day, ignored -> new ArrayList<>()).add(reading.value());
            }
        }
        if (readCapReached && !valuesByDay.isEmpty()) {
            valuesByDay.pollFirstEntry();
        }

        List<SensorDailyPoint> points = new ArrayList<>(valuesByDay.size());
        valuesByDay.forEach((day, values) -> points.add(
                new SensorDailyPoint(readingType, day, roundedMean(values), normalizedUnit, values.size())));
        return List.copyOf(points);
    }

    private static boolean isEligible(SensorReadingDocument reading, String readingType, String normalizedUnit) {
        return reading != null
                && readingType.equals(reading.readingType())
                && QUALITY_VALID.equals(reading.quality())
                && normalizedUnit.equals(reading.unit())
                && reading.value() != null
                && Double.isFinite(reading.value())
                && reading.recordedAt() != null;
    }

    private static double roundedMean(List<Double> values) {
        BigDecimal sum = BigDecimal.ZERO;
        for (Double value : values) {
            sum = sum.add(BigDecimal.valueOf(value));
        }
        return sum.divide(BigDecimal.valueOf(values.size()), 1, RoundingMode.HALF_UP).doubleValue();
    }
}
