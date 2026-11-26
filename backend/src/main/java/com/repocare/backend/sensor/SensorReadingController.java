package com.repocare.backend.sensor;

import com.repocare.backend.common.response.ApiResponse;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import com.repocare.backend.sensor.dto.GetLatestSensorReadingsResponse;
import com.repocare.backend.sensor.dto.GetSensorReadingsResponse;
import com.repocare.backend.sensor.dto.SensorReadingResponse;
import com.repocare.backend.sensor.dto.SubmitSensorReadingRequest;
import jakarta.validation.Valid;
import java.time.Instant;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/sensor-readings")
public class SensorReadingController {

    private final SensorReadingService sensorReadingService;

    public SensorReadingController(SensorReadingService sensorReadingService) {
        this.sensorReadingService = sensorReadingService;
    }

    @GetMapping
    ResponseEntity<ApiResponse<GetSensorReadingsResponse>> getReadings(
            @AuthenticationPrincipal AuthenticatedFirebasePrincipal principal,
            @RequestParam(required = false) String deviceId,
            @RequestParam(required = false) String readingType,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(required = false) Integer limit
    ) {
        return ResponseEntity.ok(ApiResponse.success(
                "Sensor readings retrieved successfully.",
                sensorReadingService.getReadings(principal, deviceId, readingType, from, to, limit)));
    }

    @GetMapping("/latest")
    ResponseEntity<ApiResponse<GetLatestSensorReadingsResponse>> getLatestReadings(
            @AuthenticationPrincipal AuthenticatedFirebasePrincipal principal,
            @RequestParam(required = false) String deviceId,
            @RequestParam(required = false) String readingType
    ) {
        return ResponseEntity.ok(ApiResponse.success(
                "Latest sensor readings retrieved successfully.",
                sensorReadingService.getLatestReadings(principal, deviceId, readingType)));
    }

    @PostMapping
    ResponseEntity<ApiResponse<SensorReadingResponse>> submitReading(
            @AuthenticationPrincipal AuthenticatedFirebasePrincipal principal,
            @Valid @RequestBody SubmitSensorReadingRequest request
    ) {
        SensorReadingSubmission submission = sensorReadingService.submitReading(principal, request);
        if (!submission.created()) {
            // A repeat of the same clientReadingId: the stored reading, nothing written (SD-1).
            return ResponseEntity.ok(ApiResponse.success("Sensor reading already submitted.", submission.reading()));
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(
                "Sensor reading submitted successfully.", submission.reading()));
    }
}
