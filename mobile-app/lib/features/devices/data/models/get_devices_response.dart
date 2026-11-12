// Mirrors the documented GET /devices response DTO.
class GetDevicesResponse {
  const GetDevicesResponse({this.devices = const []});

  final List<DeviceModel> devices;

  factory GetDevicesResponse.fromJson(Map<String, dynamic> json) {
    final devices = json['devices'];

    return GetDevicesResponse(
      devices: devices is List
          ? devices
                .whereType<Map<String, dynamic>>()
                .map(DeviceModel.fromJson)
                .toList(growable: false)
          : const [],
    );
  }
}

// Device values are displayed as returned by the backend, never inferred.
class DeviceModel {
  const DeviceModel({
    required this.deviceId,
    required this.deviceName,
    required this.deviceType,
    required this.connectionSource,
    required this.gatewayId,
    required this.status,
    required this.batteryLevel,
    required this.lastSyncAt,
    required this.createdAt,
    required this.updatedAt,
  });

  final String deviceId;
  final String deviceName;
  final String deviceType;
  final String connectionSource;
  final String? gatewayId;
  final String status;
  final int? batteryLevel;
  final String? lastSyncAt;
  final String createdAt;
  final String updatedAt;

  factory DeviceModel.fromJson(Map<String, dynamic> json) {
    final battery = json['batteryLevel'];

    return DeviceModel(
      deviceId: json['deviceId'] as String? ?? '',
      deviceName: json['deviceName'] as String? ?? '',
      deviceType: json['deviceType'] as String? ?? '',
      connectionSource: json['connectionSource'] as String? ?? '',
      gatewayId: json['gatewayId'] as String?,
      status: json['status'] as String? ?? '',
      batteryLevel: battery is num ? battery.toInt() : null,
      lastSyncAt: json['lastSyncAt'] as String?,
      createdAt: json['createdAt'] as String? ?? '',
      updatedAt: json['updatedAt'] as String? ?? '',
    );
  }
}
