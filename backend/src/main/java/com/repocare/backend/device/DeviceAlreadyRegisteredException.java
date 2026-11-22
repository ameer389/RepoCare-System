package com.repocare.backend.device;

public class DeviceAlreadyRegisteredException extends RuntimeException {

    public DeviceAlreadyRegisteredException() {
        super("Device is already registered.");
    }
}
