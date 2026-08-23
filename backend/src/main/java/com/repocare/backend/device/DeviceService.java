package com.repocare.backend.device;

import com.repocare.backend.common.exception.ResourceNotFoundException;
import com.repocare.backend.device.dto.DeviceResponse;
import com.repocare.backend.device.dto.GetDevicesResponse;
import com.repocare.backend.firebase.document.DeviceDocument;
import com.repocare.backend.firebase.repository.DeviceReadRepository;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class DeviceService {

    private final DeviceReadRepository deviceReadRepository;

    public DeviceService(DeviceReadRepository deviceReadRepository) {
        this.deviceReadRepository = deviceReadRepository;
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
