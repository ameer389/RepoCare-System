package com.repocare.backend.glucose.history;

import java.time.Instant;
import java.util.List;

/** Responses of {@code /api/v1/glucose/sources} and {@code /api/v1/glucose/history} (shared/api-contracts/glucose.md). */
public final class GlucoseHistoryDtos {

    private GlucoseHistoryDtos() {
    }

    public record SourcesResponse(List<SourceSummary> sources) {
    }

    /**
     * One stored source of the user. {@code kind}: {@code SYNC} (a live connection such as Nightscout) or
     * {@code IMPORT} (file imports, never live). {@code timeZone}: the zone of the latest import (imports only).
     */
    public record SourceSummary(String provider, String sourceId, String kind, String timeZone,
            CollectionCoverage readings, CollectionCoverage treatments) {
    }

    /** {@code lastSuccessAt}: the last complete import or synchronization of this collection. */
    public record CollectionCoverage(Instant coverageFrom, Instant coverageTo, Instant lastSuccessAt, LastRun lastRun) {
    }

    public record LastRun(Instant at, String status, int received, int accepted, int duplicate, int rejected,
            int failed) {
    }

    /**
     * Reconciled history of every source. Only values analytics may count are listed: within a source the countable
     * records, across sources one value per real measurement or dose (see {@code CrossSourceReconciler}).
     *
     * @param dataFrom      earliest stored reading of any source (may lie outside the range), or {@code null}
     * @param dataTo        latest stored reading of any source (may lie outside the range), or {@code null}
     * @param readings      CGM readings, chronological
     * @param meterReadings meter (fingerstick) readings, chronological; never part of CGM coverage or time in range
     * @param uncertain     facts that differ between sources at the same moment and are therefore not counted
     */
    public record HistoryResponse(Instant from, Instant to, Instant dataFrom, Instant dataTo, List<Reading> readings,
            List<Reading> meterReadings, List<Treatment> treatments, Uncertain uncertain) {
    }

    public record Reading(Instant recordedAt, double value, String unit, String provider) {
    }

    /** Amounts not counted (uncertain across sources) are {@code null}. */
    public record Treatment(Instant occurredAt, String type, Double carbsGrams, Double insulinUnits,
            String insulinMeasure, String bolusInitiation, String provider) {
    }

    public record Uncertain(int readings, int insulin, int carbs) {
    }
}
