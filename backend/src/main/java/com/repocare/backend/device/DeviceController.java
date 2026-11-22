package com.repocare.backend.device;

import com.repocare.backend.common.response.ApiResponse;
import com.repocare.backend.device.dto.DeviceResponse;
import com.repocare.backend.device.dto.GetDevicesResponse;
import com.repocare.backend.device.dto.RegisterDeviceRequest;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/devices")
public class DeviceController {

    private final DeviceService deviceService;

    public DeviceController(DeviceService deviceService) {
        this.deviceService = deviceService;
    }

    @GetMapping
    ResponseEntity<ApiResponse<GetDevicesResponse>> getDevices(
            @AuthenticationPrincipal AuthenticatedFirebasePrincipal principal
    ) {
        return ResponseEntity.ok(ApiResponse.success(
                "Devices retrieved successfully.",
                deviceService.getDevices(principal)));
    }

    @GetMapping("/{deviceId}")
    ResponseEntity<ApiResponse<DeviceResponse>> getDevice(
            @AuthenticationPrincipal AuthenticatedFirebasePrincipal principal,
            @PathVariable String deviceId
    ) {
        return ResponseEntity.ok(ApiResponse.success(
                "Device retrieved successfully.",
                deviceService.getDevice(principal, deviceId)));
    }

    @PostMapping("/register")
    ResponseEntity<ApiResponse<DeviceResponse>> registerDevice(
            @AuthenticationPrincipal AuthenticatedFirebasePrincipal principal,
            @Valid @RequestBody RegisterDeviceRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(
                "Device registered successfully.",
                deviceService.registerDevice(principal, request)));
    }
}
