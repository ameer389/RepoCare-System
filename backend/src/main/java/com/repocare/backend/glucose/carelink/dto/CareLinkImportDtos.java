package com.repocare.backend.glucose.carelink.dto;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Response of {@code POST /api/v1/glucose/imports/carelink-csv}. Counts and codes only: no file name, row, health
 * value, device serial number or patient detail.
 */
public final class CareLinkImportDtos {

    private CareLinkImportDtos() {
    }

    /**
     * @param result          {@code SUCCEEDED}, {@code ALREADY_IMPORTED} (nothing new) or {@code PARTIAL_FAILURE}
     *                        (some records were not saved: retry, nothing is counted twice)
     * @param observedFrom    earliest CGM reading time in the file (UTC), or {@code null}
     * @param observedTo      latest CGM reading time in the file (UTC), or {@code null}
     * @param insulinComplete always {@code false}: basal and automatic insulin are not in the CSV as deliveries
     */
    public record ImportResponse(
            String result,
            String timeZone,
            Instant importedAt,
            Instant observedFrom,
            Instant observedTo,
            List<ImportedSource> sources,
            Totals totals,
            Map<String, RecordCounts> records,
            Rows rows,
            Map<String, Integer> warnings,
            boolean insulinComplete
    ) {
    }

    /** {@code sourceId} is a per-user pseudonym of the device (never its serial number). */
    public record ImportedSource(String provider, String sourceId, String deviceModel) {
    }

    /**
     * @param rejected    rows that could not be read plus records the validation refused
     * @param unsupported rows of kinds RepoCare does not import (basal, alerts, daily aggregates, ...)
     * @param uncertain   rows held back because their meaning is not certain, plus records that conflict with
     *                    an earlier import of the same moment
     */
    public record Totals(int accepted, int updated, int duplicate, int rejected, int unsupported, int uncertain,
            int failed) {
    }

    /** Storage outcome of one kind of record (CGM, METER, INSULIN, CARBS). */
    public record RecordCounts(int received, int accepted, int updated, int duplicate, int conflicting, int rejected,
            int failed, Map<String, Integer> rejectionReasons) {
    }

    /** Every data row of the file ends in exactly one of these. {@code linked}: bolus start rows joined to a delivery. */
    public record Rows(int total, int imported, int linked, Map<String, Integer> unsupported,
            Map<String, Integer> uncertain, Map<String, Integer> rejected) {
    }
}
