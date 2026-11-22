package com.repocare.backend.sensor;

import java.time.LocalDate;

/**
 * One processed daily value for one reading type: the mean of that Asia/Riyadh calendar day's {@code VALID} readings,
 * rounded to one decimal, in the reading type's normalized unit.
 */
public record SensorDailyPoint(
        String readingType,
        LocalDate date,
        double value,
        String unit,
        int readingCount
) {
}
