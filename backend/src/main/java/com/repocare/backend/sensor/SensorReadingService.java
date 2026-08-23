package com.repocare.backend.sensor;

import com.repocare.backend.common.exception.InvalidFilterException;
import com.repocare.backend.firebase.document.SensorReadingDocument;
import com.repocare.backend.firebase.repository.SensorReadingReadRepository;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import com.repocare.backend.sensor.dto.GetLatestSensorReadingsResponse;
import com.repocare.backend.sensor.dto.GetSensorReadingsResponse;
import com.repocare.backend.sensor.dto.SensorReadingResponse;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;

@Service
public class SensorReadingService {

    private static final int DEFAULT_LIMIT = 50;
    private static final int MAX_LIMIT = 200;
    private static final Set<String> READING_TYPES = Set.of("heartRate", "spo2", "stressLevel", "glucose");

    private final SensorReadingReadRepository sensorReadingReadRepository;

    public SensorReadingService(SensorReadingReadRepository sensorReadingReadRepository) {
        this.sensorReadingReadRepository = sensorReadingReadRepository;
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

    private void validateReadingType(String readingType) {
        if (readingType != null && !READING_TYPES.contains(readingType)) {
            throw new InvalidFilterException("readingType", "Reading type is not supported.");
        }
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
