package com.repocare.backend.glucose.carelink;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * CareLink CSV import settings ({@code repocare.glucose.carelink-csv.*}). Every limit has a default that fits a real
 * 30-day CareLink Personal export (about 1 MB and 10,000 rows) with a wide margin.
 *
 * @param enabled        registers the import endpoint; off by default, like every new provider
 * @param maxFileBytes   larger uploads are refused before parsing (must stay below the multipart limit)
 * @param maxRecords     CSV records (rows, including headers and blank lines) per file
 * @param maxColumns     columns per row
 * @param maxFieldChars  characters per value
 * @param maxSpan        latest minus earliest data row time; also bounded by the 92-day storage read limit
 */
@ConfigurationProperties(prefix = "repocare.glucose.carelink-csv")
public record CareLinkCsvProperties(
        boolean enabled,
        Long maxFileBytes,
        Integer maxRecords,
        Integer maxColumns,
        Integer maxFieldChars,
        Duration maxSpan
) {

    public CareLinkCsvProperties {
        maxFileBytes = maxFileBytes == null ? 5L * 1024 * 1024 : maxFileBytes;
        maxRecords = maxRecords == null ? 60_000 : maxRecords;
        maxColumns = maxColumns == null ? 100 : maxColumns;
        maxFieldChars = maxFieldChars == null ? 512 : maxFieldChars;
        maxSpan = maxSpan == null ? Duration.ofDays(92) : maxSpan;
        if (maxFileBytes <= 0 || maxRecords <= 0 || maxColumns <= 0 || maxFieldChars <= 0 || maxSpan.isNegative()
                || maxSpan.isZero() || maxSpan.compareTo(Duration.ofDays(92)) > 0) {
            throw new IllegalArgumentException("CareLink CSV limits must be positive; maxSpan at most 92 days.");
        }
    }

    public static CareLinkCsvProperties defaults() {
        return new CareLinkCsvProperties(false, null, null, null, null, null);
    }
}
