package com.repocare.backend.glucose.nightscout.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;

/** Request and response DTOs of {@code /api/v1/devices/nightscout} (shared/api-contracts/nightscout.md). */
public final class NightscoutDtos {

    private NightscoutDtos() {
    }

    /** The access key is never echoed back, logged or stored in plaintext. */
    public record ConnectRequest(
            @NotBlank @Size(max = 300) String siteUrl,
            @NotBlank @Size(max = 180) String accessKey
    ) {

        @Override
        public String toString() {
            return "ConnectRequest[siteUrl=<redacted>, accessKey=<redacted>]";
        }
    }

    public record LatestReading(Instant recordedAt, double valueMgDl, String trend) {
    }

    public record StatusResponse(
            String state,
            String siteHost,
            Instant connectedAt,
            Instant lastSyncAt,
            Instant lastAttemptAt,
            String lastSyncResult,
            LatestReading latestReading,
            Long latestReadingAgeMinutes,
            boolean automaticSync,
            Instant nextSyncAt
    ) {
    }

    public record CollectionSync(
            int received,
            int accepted,
            int updated,
            int duplicate,
            int stale,
            int conflicting,
            int rejected,
            int failed,
            boolean complete
    ) {
    }

    public record SyncResponse(
            String result,
            CollectionSync readings,
            CollectionSync treatments,
            int unsupportedTreatments,
            int deletedAtSource,
            StatusResponse status
    ) {
    }

    public record Reading(Instant recordedAt, double value, String unit, String direction) {
    }

    public record Treatment(
            Instant occurredAt,
            String type,
            Double carbsGrams,
            Double insulinUnits,
            String insulinMeasure,
            String bolusInitiation
    ) {
    }

    public record GlucoseResponse(Instant from, Instant to, List<Reading> readings, List<Treatment> treatments) {
    }

    public record LastRun(Instant at, String status, int received, int accepted, int rejected, int failed) {
    }

    public record CollectionCoverage(Instant coverageFrom, Instant coverageTo, Instant lastSuccessAt, LastRun lastRun) {
    }

    public record CoverageResponse(
            int initialHistoryDays,
            Double availableHistoryDays,
            CollectionCoverage readings,
            CollectionCoverage treatments
    ) {
    }
}
