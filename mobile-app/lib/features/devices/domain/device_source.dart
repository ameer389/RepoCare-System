// Health data sources offered on the Devices screen.
enum DeviceSource {
  googleHealth,
  repoCareBand,
  // Nightscout glucose readings, read through the backend.
  glucoseInsights;

  // Matches a backend device record to this source using documented
  // device-type values only, so no connection state is ever guessed.
  bool matchesDeviceType(String deviceType) {
    final normalized = deviceType.trim().toUpperCase();
    return switch (this) {
      // The Google Health device identifier is defined with its backend
      // contract; until then no backend record is treated as Google Health.
      DeviceSource.googleHealth => false,
      DeviceSource.repoCareBand => normalized == 'REPOCARE_BAND',
      // A provider connection with its own status endpoint, never a device
      // record.
      DeviceSource.glucoseInsights => false,
    };
  }

  // Data each source is designed to provide. Google Health availability is
  // confirmed per account during integration, so the UI labels it as such.
  List<DeviceDataType> get dataTypes {
    return switch (this) {
      DeviceSource.googleHealth => const [
        DeviceDataType.steps,
        DeviceDataType.sleep,
        DeviceDataType.heartRate,
        DeviceDataType.heartRateVariability,
        DeviceDataType.spo2,
      ],
      // RepoCare Band V1: fingertip HR and SpO2 estimate, wrist skin
      // temperature, and the experimental stress estimate (scored on the
      // phone from the band's PRV). Steps are not a V1 metric.
      DeviceSource.repoCareBand => const [
        DeviceDataType.heartRate,
        DeviceDataType.spo2,
        DeviceDataType.wristTemperature,
        DeviceDataType.stress,
      ],
      DeviceSource.glucoseInsights => const [DeviceDataType.glucose],
    };
  }
}

enum DeviceDataType {
  steps,
  sleep,
  heartRate,
  heartRateVariability,
  spo2,
  wristTemperature,
  stress,
  glucose,
}

// Display status for a source, derived from backend device status values.
enum DeviceSourceStatus {
  notConnected,
  connected,
  synced,
  disconnected,
  lowBattery,
  reconnectRequired,
  unknown,
  unavailable,
  checking;

  static DeviceSourceStatus fromBackendStatus(String status) {
    return switch (status.trim().toUpperCase()) {
      'CONNECTED' => DeviceSourceStatus.connected,
      'SYNCED' => DeviceSourceStatus.synced,
      'DISCONNECTED' => DeviceSourceStatus.disconnected,
      'LOW_BATTERY' => DeviceSourceStatus.lowBattery,
      _ => DeviceSourceStatus.unknown,
    };
  }
}
