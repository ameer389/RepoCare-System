// Health data sources offered on the Devices screen.
enum DeviceSource {
  googleHealth,
  repoCareBand,
  medtronic;

  // Matches a backend device record to this source using documented
  // device-type values only, so no connection state is ever guessed.
  bool matchesDeviceType(String deviceType) {
    final normalized = deviceType.trim().toUpperCase();
    return switch (this) {
      // The Google Health device identifier is defined with its backend
      // contract; until then no backend record is treated as Google Health.
      DeviceSource.googleHealth => false,
      DeviceSource.repoCareBand => normalized == 'REPOCARE_BAND',
      DeviceSource.medtronic => normalized == 'GLUCOSE_API_SOURCE',
    };
  }
}

// Display status for a source, derived from backend device status values.
enum DeviceSourceStatus {
  notConnected,
  connected,
  synced,
  disconnected,
  lowBattery,
  unknown,
  unavailable;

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
