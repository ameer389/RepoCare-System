package com.repocare.backend.device;

import com.repocare.backend.common.exception.InvalidFilterException;
import com.repocare.backend.common.exception.ResourceNotFoundException;
import com.repocare.backend.device.dto.DeviceResponse;
import com.repocare.backend.device.dto.GetDevicesResponse;
import com.repocare.backend.device.dto.RegisterDeviceRequest;
import com.repocare.backend.firebase.document.DeviceDocument;
import com.repocare.backend.firebase.repository.DeviceReadRepository;
import com.repocare.backend.firebase.repository.DeviceWriteRepository;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class DeviceService {

    static final Set<String> DEVICE_TYPES = Set.of(
            "REPOCARE_BAND",
            "HEART_RATE_SENSOR",
            "OXIMETER",
            "GSR_STRESS_SENSOR",
            "GLUCOSE_API_SOURCE",
            "UNKNOWN_DEVICE");
    // Raspberry Pi gateway and external API sources have their own onboarding paths.
    static final Set<String> REGISTRATION_SOURCES = Set.of("FLUTTER_BLE", "MANUAL_TEST");
    static final int MAX_DEVICE_NAME_LENGTH = 60;
    private static final String STATUS_CONNECTED = "CONNECTED";

    private final DeviceReadRepository deviceReadRepository;
    private final DeviceWriteRepository deviceWriteRepository;
    private final Clock clock;

    @Autowired
    public DeviceService(DeviceReadRepository deviceReadRepository, DeviceWriteRepository deviceWriteRepository) {
        this(deviceReadRepository, deviceWriteRepository, Clock.systemUTC());
    }

    DeviceService(DeviceReadRepository deviceReadRepository, DeviceWriteRepository deviceWriteRepository, Clock clock) {
        this.deviceReadRepository = deviceReadRepository;
        this.deviceWriteRepository = deviceWriteRepository;
        this.clock = clock;
    }

    public GetDevicesResponse getDevices(AuthenticatedFirebasePrincipal principal) {
        List<DeviceResponse> devices = deviceReadRepository.findByUidOrderByUpdatedAtDesc(principal.uid())
                .stream()
                .map(this::toResponse)
                .toList();
        return new GetDevicesResponse(devices);
    }

    public DeviceResponse getDevice(AuthenticatedFirebasePrincipal principal, String deviceId) {
        return deviceReadRepository.findByUidAndDeviceId(principal.uid(), deviceId)
                .map(this::toResponse)
                .orElseThrow(() -> new ResourceNotFoundException("Device not found."));
    }

    public DeviceResponse registerDevice(AuthenticatedFirebasePrincipal principal, RegisterDeviceRequest request) {
        String deviceName = validateDeviceName(request.deviceName());
        validateDeviceType(request.deviceType());
        validateRegistrationSource(request.connectionSource());
        if (request.gatewayId() != null) {
            throw new InvalidFilterException("gatewayId", "Gateway ID must be empty for this connection source.");
        }

        String uid = principal.uid();
        boolean alreadyRegistered = deviceReadRepository.existsByUidAndDeviceTypeAndConnectionSource(
                uid, request.deviceType(), request.connectionSource());
        if (alreadyRegistered) {
            throw new DeviceAlreadyRegisteredException();
        }

        Instant now = clock.instant();
        String deviceId = "dev_" + UUID.randomUUID();
        DeviceDocument device = new DeviceDocument(
                deviceId,
                uid,
                deviceId,
                deviceName,
                request.deviceType(),
                request.connectionSource(),
                null,
                STATUS_CONNECTED,
                null,
                null,
                now,
                now);
        deviceWriteRepository.create(device);
        return toResponse(device);
    }

    private String validateDeviceName(String deviceName) {
        String trimmed = deviceName.trim();
        if (trimmed.isEmpty()) {
            throw new InvalidFilterException("deviceName", "Device name is required.");
        }
        if (trimmed.length() > MAX_DEVICE_NAME_LENGTH) {
            throw new InvalidFilterException("deviceName",
                    "Device name must be at most " + MAX_DEVICE_NAME_LENGTH + " characters.");
        }
        // SD-6: the name is shown on the dashboard and copied into every reading; no line breaks or control characters.
        if (trimmed.chars().anyMatch(Character::isISOControl)) {
            throw new InvalidFilterException("deviceName", "Device name must not contain control characters.");
        }
        return trimmed;
    }

    private void validateDeviceType(String deviceType) {
        if (!DEVICE_TYPES.contains(deviceType)) {
            throw new InvalidFilterException("deviceType", "Device type is not supported.");
        }
    }

    private void validateRegistrationSource(String connectionSource) {
        if (!REGISTRATION_SOURCES.contains(connectionSource)) {
            throw new InvalidFilterException("connectionSource",
                    "Connection source is not allowed for device registration.");
        }
    }

    private DeviceResponse toResponse(DeviceDocument device) {
        return new DeviceResponse(
                device.deviceId(),
                device.deviceName(),
                device.deviceType(),
                device.connectionSource(),
                device.gatewayId(),
                device.status(),
                device.batteryLevel(),
                device.lastSyncAt(),
                device.createdAt(),
                device.updatedAt());
    }
}
