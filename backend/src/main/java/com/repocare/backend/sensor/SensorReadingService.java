package com.repocare.backend.sensor;

import com.repocare.backend.common.exception.InvalidFilterException;
import com.repocare.backend.common.exception.ResourceNotFoundException;
import com.repocare.backend.common.time.RepoCareTime;
import com.repocare.backend.firebase.FirestorePersistenceException;
import com.repocare.backend.firebase.document.DeviceDocument;
import com.repocare.backend.firebase.document.SensorReadingDocument;
import com.repocare.backend.firebase.repository.DeviceReadRepository;
import com.repocare.backend.firebase.repository.SensorReadingReadRepository;
import com.repocare.backend.firebase.repository.SensorReadingSubmissionRepository;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import com.repocare.backend.sensor.dto.GetLatestSensorReadingsResponse;
import com.repocare.backend.sensor.dto.GetSensorReadingsResponse;
import com.repocare.backend.sensor.dto.SensorReadingResponse;
import com.repocare.backend.sensor.dto.SubmitSensorReadingRequest;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class SensorReadingService {

    private static final int DEFAULT_LIMIT = 50;
    private static final int MAX_LIMIT = 200;
    // The shared reading types and their normalized units (shared/domain/sensor-readings.md).
    private static final Map<String, String> NORMALIZED_UNITS = Map.of(
            "heartRate", "bpm",
            "spo2", "percent",
            "bodyTemperature", "celsius",
            "stressLevel", "score",
            "glucose", "mg/dL");
    private static final Set<String> READING_TYPES = NORMALIZED_UNITS.keySet();
    // Flutter BLE and manual test are the only sources this endpoint accepts. Gateway readings use hardware ingestion.
    private static final Set<String> SUBMISSION_SOURCES = Set.of("FLUTTER_BLE", "MANUAL_TEST");
    private static final Duration MAX_FUTURE_SKEW = Duration.ofMinutes(5);
    private static final Duration MAX_AGE = Duration.ofDays(7);
    private static final String QUALITY_VALID = "VALID";
    private static final String QUALITY_SUSPECT = "SUSPECT";
    private static final String QUALITY_UNKNOWN = "UNKNOWN";
    /**
     * {@code clientReadingId} (SD-1): 1-64 characters, letters, digits, '.', '_', ':' or '-', starting with a letter or
     * digit. The RepoCare Band sends {@code {serial}-{bootId}-{sequence}}.
     */
    static final Pattern CLIENT_READING_ID = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._:-]{0,63}");

    /** Reading types that get processed daily points, in a fixed order. */
    public static final List<String> DAILY_READING_TYPES = List.of("heartRate", "spo2", "bodyTemperature");
    /** Window used when the caller gives no {@code from}: 30 Asia/Riyadh calendar days ending on {@code to}. */
    static final int DEFAULT_DAILY_WINDOW_DAYS = 30;
    /**
     * Most readings read per reading type for one daily-average request. The read keeps the newest readings; when the
     * cap is hit, the oldest, possibly partial, day is dropped instead of being averaged from incomplete data.
     */
    static final int DAILY_READ_LIMIT_PER_TYPE = 2000;

    private final SensorReadingReadRepository sensorReadingReadRepository;
    private final DeviceReadRepository deviceReadRepository;
    private final SensorReadingSubmissionRepository sensorReadingSubmissionRepository;
    private final Clock clock;

    @Autowired
    public SensorReadingService(
            SensorReadingReadRepository sensorReadingReadRepository,
            DeviceReadRepository deviceReadRepository,
            SensorReadingSubmissionRepository sensorReadingSubmissionRepository
    ) {
        this(sensorReadingReadRepository, deviceReadRepository, sensorReadingSubmissionRepository, Clock.systemUTC());
    }

    SensorReadingService(
            SensorReadingReadRepository sensorReadingReadRepository,
            DeviceReadRepository deviceReadRepository,
            SensorReadingSubmissionRepository sensorReadingSubmissionRepository,
            Clock clock
    ) {
        this.sensorReadingReadRepository = sensorReadingReadRepository;
        this.deviceReadRepository = deviceReadRepository;
        this.sensorReadingSubmissionRepository = sensorReadingSubmissionRepository;
        this.clock = clock;
    }

    public GetSensorReadingsResponse getReadings(
            AuthenticatedFirebasePrincipal principal,
            String deviceId,
            String readingType,
            Instant from,
            Instant to,
            Integer limit
    ) {
        validateReadingType(readingType);
        int boundedLimit = boundedLimit(limit);
        if (from != null && to != null && from.isAfter(to)) {
            throw new InvalidFilterException("from", "From must be on or before to.");
        }
        List<SensorReadingResponse> readings = sensorReadingReadRepository
                .findByUid(principal.uid(), blankToNull(deviceId), readingType, from, to, boundedLimit)
                .stream()
                .map(this::toResponse)
                .toList();
        return new GetSensorReadingsResponse(readings);
    }

    public GetLatestSensorReadingsResponse getLatestReadings(
            AuthenticatedFirebasePrincipal principal,
            String deviceId,
            String readingType
    ) {
        validateReadingType(readingType);
        Map<String, SensorReadingResponse> latestByDeviceAndType = new LinkedHashMap<>();
        sensorReadingReadRepository
                .findLatestCandidatesByUid(principal.uid(), blankToNull(deviceId), readingType, MAX_LIMIT)
                .stream()
                .map(this::toResponse)
                .forEach(reading -> latestByDeviceAndType.putIfAbsent(
                        reading.deviceId() + ":" + reading.readingType(),
                        reading));
        return new GetLatestSensorReadingsResponse(List.copyOf(latestByDeviceAndType.values()));
    }

    /**
     * Daily averages per reading type for {@link #DAILY_READING_TYPES}, computed on read from {@code sensorReadings}.
     * {@code from} and {@code to} are inclusive Asia/Riyadh calendar days. {@code to} defaults to today and {@code from}
     * to the {@link #DEFAULT_DAILY_WINDOW_DAYS}-day window ending on {@code to}. Every listed type is present in the
     * result, with an empty list when it has no eligible days.
     */
    public Map<String, List<SensorDailyPoint>> getDailyAverages(String uid, LocalDate from, LocalDate to) {
        LocalDate lastDay = to != null ? to : RepoCareTime.today(clock);
        LocalDate firstDay = from != null ? from : lastDay.minusDays(DEFAULT_DAILY_WINDOW_DAYS - 1L);
        Instant windowStart = firstDay.atStartOfDay(RepoCareTime.BUSINESS_ZONE).toInstant();
        // The repository's upper bound is inclusive, so stop one nanosecond before the next day starts.
        Instant windowEnd = lastDay.plusDays(1).atStartOfDay(RepoCareTime.BUSINESS_ZONE).toInstant().minusNanos(1);

        Map<String, List<SensorDailyPoint>> pointsByType = new LinkedHashMap<>();
        for (String readingType : DAILY_READING_TYPES) {
            List<SensorReadingDocument> readings = firstDay.isAfter(lastDay)
                    ? List.of()
                    : sensorReadingReadRepository.findByUid(
                            uid, null, readingType, windowStart, windowEnd, DAILY_READ_LIMIT_PER_TYPE);
            pointsByType.put(readingType, SensorDailyAggregator.aggregate(readingType,
                    NORMALIZED_UNITS.get(readingType), readings, readings.size() >= DAILY_READ_LIMIT_PER_TYPE));
        }
        return pointsByType;
    }

    /**
     * Stores a reading. Without {@code clientReadingId} every call creates a new reading. With it, the reading id is
     * derived from uid, reading type and {@code clientReadingId}, and a repeat returns the stored reading unchanged
     * with {@code created = false} (SD-1, shared/dto-specs/Sensor-Readings/SubmitSensorReadingRequest.md).
     */
    public SensorReadingSubmission submitReading(
            AuthenticatedFirebasePrincipal principal,
            SubmitSensorReadingRequest request
    ) {
        validateSubmissionSource(request.source());
        validateReadingType(request.readingType());
        validateUnit(request.readingType(), request.unit());
        validateValue(request.value());
        validateClientReadingId(request.clientReadingId());
        Instant now = clock.instant();
        validateRecordedAt(request.recordedAt(), now);

        String uid = principal.uid();
        // Looked up by uid and deviceId together, so another user's device is reported as not found.
        DeviceDocument device = deviceReadRepository.findByUidAndDeviceId(uid, request.deviceId())
                .orElseThrow(() -> new ResourceNotFoundException("Device not found."));

        String readingId = request.clientReadingId() == null
                ? "reading_" + UUID.randomUUID()
                : clientKeyedReadingId(uid, request.readingType(), request.clientReadingId());
        SensorReadingDocument reading = new SensorReadingDocument(
                readingId,
                uid,
                readingId,
                device.deviceId(),
                device.deviceName(),
                request.readingType(),
                request.value(),
                NORMALIZED_UNITS.get(request.readingType()),
                evaluateQuality(request.readingType(), request.value()),
                request.source(),
                request.recordedAt(),
                now,
                null);
        if (request.clientReadingId() == null) {
            // One atomic batch: the reading and the device sync state are saved together or not at all.
            sensorReadingSubmissionRepository.saveReadingAndMarkDeviceSynced(reading, device.firestoreDocumentId(),
                    now);
            return new SensorReadingSubmission(toResponse(reading), true);
        }
        // One transaction: create the reading and mark the device synced, or return the reading stored earlier.
        Optional<SensorReadingDocument> stored = sensorReadingSubmissionRepository
                .createReadingIfAbsentAndMarkDeviceSynced(reading, device.firestoreDocumentId(), now);
        if (stored.isEmpty()) {
            return new SensorReadingSubmission(toResponse(reading), true);
        }
        if (!uid.equals(stored.get().uid())) {
            // The id hashes the uid, so this cannot happen by accident; never return another user's reading.
            throw new FirestorePersistenceException("Stored sensor reading does not belong to the caller.");
        }
        return new SensorReadingSubmission(toResponse(stored.get()), false);
    }

    /**
     * Deterministic reading id for a client-keyed reading: SHA-256 over uid, reading type and clientReadingId, so the
     * id reveals none of them and two users (or two reading types of one Band result) never share an id.
     */
    static String clientKeyedReadingId(String uid, String readingType, String clientReadingId) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(
                    (uid + "\n" + readingType + "\n" + clientReadingId).getBytes(StandardCharsets.UTF_8));
            return "reading_" + HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available.", exception);
        }
    }

    private void validateClientReadingId(String clientReadingId) {
        if (clientReadingId != null && !CLIENT_READING_ID.matcher(clientReadingId).matches()) {
            throw new InvalidFilterException("clientReadingId",
                    "Client reading ID must be 1 to 64 letters, digits, '.', '_', ':' or '-', "
                            + "starting with a letter or digit.");
        }
    }

    private void validateReadingType(String readingType) {
        if (readingType != null && !READING_TYPES.contains(readingType)) {
            throw new InvalidFilterException("readingType", "Reading type is not supported.");
        }
    }

    private void validateSubmissionSource(String source) {
        if (!SUBMISSION_SOURCES.contains(source)) {
            throw new InvalidFilterException("source", "Source is not allowed for sensor reading submission.");
        }
    }

    private void validateUnit(String readingType, String unit) {
        String expectedUnit = NORMALIZED_UNITS.get(readingType);
        if (!expectedUnit.equals(unit)) {
            throw new InvalidFilterException("unit", "Unit must be " + expectedUnit + " for " + readingType + ".");
        }
    }

    private void validateValue(Double value) {
        if (value == null || !Double.isFinite(value) || value <= 0) {
            throw new InvalidFilterException("value", "Value must be a finite number greater than zero.");
        }
    }

    private void validateRecordedAt(Instant recordedAt, Instant now) {
        if (recordedAt.isAfter(now.plus(MAX_FUTURE_SKEW))) {
            throw new InvalidFilterException("recordedAt",
                    "Recorded timestamp must not be more than 5 minutes in the future.");
        }
        if (recordedAt.isBefore(now.minus(MAX_AGE))) {
            throw new InvalidFilterException("recordedAt", "Recorded timestamp must be within the last 7 days.");
        }
    }

    // Backend-owned thresholds for BLE readings. Bounds are inclusive. Other reading types are not evaluated yet.
    private String evaluateQuality(String readingType, double value) {
        return switch (readingType) {
            case "heartRate" -> withinRange(value, 25, 250);
            case "spo2" -> withinRange(value, 70, 100);
            case "bodyTemperature" -> withinRange(value, 30, 43);
            default -> QUALITY_UNKNOWN;
        };
    }

    private String withinRange(double value, double min, double max) {
        return value >= min && value <= max ? QUALITY_VALID : QUALITY_SUSPECT;
    }

    private int boundedLimit(Integer limit) {
        if (limit == null) {
            return DEFAULT_LIMIT;
        }
        if (limit < 1 || limit > MAX_LIMIT) {
            throw new InvalidFilterException("limit", "Limit must be between 1 and 200.");
        }
        return limit;
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    private SensorReadingResponse toResponse(SensorReadingDocument reading) {
        return new SensorReadingResponse(
                reading.readingId(),
                reading.deviceId(),
                reading.deviceName(),
                reading.readingType(),
                reading.value(),
                reading.unit(),
                reading.quality(),
                reading.source(),
                reading.recordedAt(),
                reading.receivedAt(),
                reading.syncBatchId());
    }
}
