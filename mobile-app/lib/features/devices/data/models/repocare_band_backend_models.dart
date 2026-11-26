// Request bodies for the RepoCare Band backend calls. Shapes follow
// shared/dto-specs/Devices/RegisterDeviceRequest.md and
// shared/dto-specs/Sensor-Readings/SubmitSensorReadingRequest.md.

class RegisterDeviceRequest {
  const RegisterDeviceRequest({
    required this.deviceName,
    required this.deviceType,
    required this.connectionSource,
    this.gatewayId,
  });

  // The documented Flutter BLE registration of the RepoCare Band.
  static const repoCareBand = RegisterDeviceRequest(
    deviceName: 'RepoCare Band',
    deviceType: 'REPOCARE_BAND',
    connectionSource: 'FLUTTER_BLE',
  );

  final String deviceName;
  final String deviceType;
  final String connectionSource;
  final String? gatewayId;

  Map<String, Object?> toJson() => {
    'deviceName': deviceName,
    'deviceType': deviceType,
    'connectionSource': connectionSource,
    'gatewayId': gatewayId,
  };
}

// The backend owns quality, normalization and storage: Flutter never sends a
// quality value.
class SubmitSensorReadingRequest {
  const SubmitSensorReadingRequest({
    required this.deviceId,
    required this.readingType,
    required this.value,
    required this.unit,
    required this.recordedAt,
    this.source = 'FLUTTER_BLE',
    this.clientReadingId,
  });

  final String deviceId;
  final String readingType;
  final double value;
  final String unit;
  final DateTime recordedAt;
  final String source;
  // Only sent when the band exposes the identifiers the contract requires
  // ({serial}-{bootId}-{sequence}); V1 firmware does not (see
  // hardware/protocols/REPOCARE_BAND_BLE_PROTOCOL.md), so it is omitted.
  final String? clientReadingId;

  Map<String, Object?> toJson() => {
    'deviceId': deviceId,
    'readingType': readingType,
    'value': value,
    'unit': unit,
    'recordedAt': recordedAt.toUtc().toIso8601String(),
    'source': source,
    if (clientReadingId != null) 'clientReadingId': clientReadingId,
  };
}

enum SubmitReadingOutcome { created, alreadySubmitted }

class DeviceAlreadyRegisteredException implements Exception {
  const DeviceAlreadyRegisteredException();

  @override
  String toString() => 'DeviceAlreadyRegisteredException';
}
